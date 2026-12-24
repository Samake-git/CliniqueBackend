package Gestion.Clinique.Samake.Caisse;

import Gestion.Clinique.Samake.Journal.JournalService;
import Gestion.Clinique.Samake.Model.ReglementFacture;
import Gestion.Clinique.Samake.Model.ReglementFacture.Mode;
import Gestion.Clinique.Samake.Model.Utilisateur;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/**
 * Sessions de caisse : ouverture (fond de caisse), calcul en continu de ce que le tiroir doit contenir, clôture avec
 * billetage, déclaration des paiements électroniques, justification des écarts et signature, puis visa de la direction.
 * Après la clôture, les reçus de la session ne peuvent plus être annulés que par la direction.
 */
@Service
public class SessionsCaisseService {
    static final ZoneId BAMAKO = ZoneId.of("Africa/Bamako");
    /** Coupures en circulation (BCEAO) : B = billet, P = pièce. */
    public static final Map<String, Integer> COUPURES = coupures();
    private static final long MAX_MONTANT = 10_000_000_000L;
    private static final int MAX_SIGNATURE = 200_000;

    private final SessionCaisseRepository sessions;
    private final JournalService journal;
    private final Gestion.Clinique.Samake.Repository.UtilisateurRepository utilisateurs;

    public SessionsCaisseService(SessionCaisseRepository sessions, JournalService journal,
                                 Gestion.Clinique.Samake.Repository.UtilisateurRepository utilisateurs) {
        this.sessions = sessions;
        this.journal = journal;
        this.utilisateurs = utilisateurs;
    }

    private static Map<String, Integer> coupures() {
        Map<String, Integer> c = new LinkedHashMap<>();
        for (int b : new int[]{10000, 5000, 2000, 1000, 500}) c.put("B" + b, b);
        for (int p : new int[]{500, 250, 200, 100, 50, 25, 10, 5}) c.put("P" + p, p);
        return Collections.unmodifiableMap(c);
    }

    // ---------------------------------------------------------------- Vues

    public record Totaux(long especes, long mobile, long carte, long virement, long directs, long sorties, int recus, int annules) {
        public long total() { return especes + mobile + carte + virement; }
    }
    public record VueSession(@Gestion.Clinique.Samake.Numerotation.Numerote(Gestion.Clinique.Samake.Numerotation.GenreNumero.SESSION_CAISSE) Long id, String statut, Long caissierId, String caissier, Instant ouverteLe, long fondInitial,
                             boolean ouvertureAutomatique, Totaux encaisse, long attenduEspeces,
                             Instant clotureLe, Map<String, Integer> billetage, long especesComptees, long mobileDeclare, long carteDeclare,
                             long virementDeclare, long ecartEspeces, long ecartElectronique, String justification, long fondLaisse,
                             long versement, String signatureCaissier, Instant viseLe, String viseParNom, String commentaireVisa,
                             List<CaisseCentraleService.VueRecu> recus) {}
    public record Ouverture(Long fondInitial) {}
    public record Cloture(Map<String, Integer> billetage, Long mobileDeclare, Long carteDeclare, Long virementDeclare,
                          String justification, Long fondLaisse, String signature) {}
    public record Visa(String commentaire) {}
    public record Resume(LocalDate du, LocalDate au, int sessions, int ouvertes, int aViser, long encaisse, long ecartEspeces,
                         int sessionsAvecEcart, List<VueSession> liste) {}

    // ---------------------------------------------------------------- Ouverture

    /** Session ouverte du caissier, ou null. */
    @Transactional(readOnly = true)
    public VueSession courante(Utilisateur caissier, CaisseCentraleService centrale) {
        return sessions.ouvertes(caissier.getId()).stream().findFirst().map(s -> vue(s, centrale, false)).orElse(null);
    }

    /** Fond proposé à l'ouverture : celui laissé dans le tiroir à la dernière clôture. */
    @Transactional(readOnly = true)
    public long fondPropose(Long caissierId) {
        return sessions.findFirstByCaissierIdAndStatutNotOrderByIdDesc(caissierId, SessionCaisse.Statut.OUVERTE)
            .map(SessionCaisse::getFondLaisse).orElse(0L);
    }

    @Transactional
    public SessionCaisse ouvrir(Utilisateur caissier, Ouverture demande) {
        utilisateurs.verrouiller(caissier.getId());
        if (!sessions.ouvertesVerrou(caissier.getId()).isEmpty())
            throw erreur(HttpStatus.CONFLICT, "Votre caisse est déjà ouverte. Clôturez-la avant d’en ouvrir une nouvelle.");
        long fond = demande == null || demande.fondInitial() == null ? fondPropose(caissier.getId()) : montant(demande.fondInitial(), "Fond de caisse");
        SessionCaisse s = sessions.save(new SessionCaisse(caissier.getId(), JournalService.nom(caissier), fond, false));
        journal.tracer("CAISSE", s.getId(), "CAISSE_OUVERTE", "Fond de caisse : " + fcfa(fond));
        return s;
    }

    /** Session dans laquelle ranger un encaissement : l'ouverte, sinon une nouvelle avec le fond reporté. */
    @Transactional
    public SessionCaisse pourEncaisser(Utilisateur caissier) {
        if (caissier == null) return null;
        var ouvertes = sessions.ouvertesVerrou(caissier.getId());
        if (ouvertes.isEmpty()) { // deux premiers encaissements au même instant n'ouvrent pas deux caisses
            utilisateurs.verrouiller(caissier.getId());
            ouvertes = sessions.ouvertesVerrou(caissier.getId());
        }
        if (!ouvertes.isEmpty()) return ouvertes.get(0);
        SessionCaisse s = sessions.save(new SessionCaisse(caissier.getId(), JournalService.nom(caissier), fondPropose(caissier.getId()), true));
        journal.tracer("CAISSE", s.getId(), "CAISSE_OUVERTE", "Ouverture au premier encaissement, fond reporté : " + fcfa(s.getFondInitial()));
        return s;
    }

    // ---------------------------------------------------------------- Clôture

    @Transactional
    public VueSession cloturer(Long id, Cloture demande, Utilisateur caissier, CaisseCentraleService centrale) {
        SessionCaisse s = sessions.verrouiller(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Session de caisse introuvable."));
        if (!s.getCaissierId().equals(caissier.getId())) throw erreur(HttpStatus.FORBIDDEN, "Seul le caissier de cette session peut la clôturer.");
        if (s.getStatut() != SessionCaisse.Statut.OUVERTE) throw erreur(HttpStatus.CONFLICT, "Cette caisse est déjà clôturée.");
        if (demande == null || demande.billetage() == null) throw erreur(HttpStatus.BAD_REQUEST, "Comptez les billets et pièces du tiroir.");

        Map<String, Integer> billetage = new LinkedHashMap<>();
        long especes = 0;
        for (var e : demande.billetage().entrySet()) {
            Integer valeur = COUPURES.get(e.getKey());
            if (valeur == null) throw erreur(HttpStatus.BAD_REQUEST, "Coupure inconnue : " + e.getKey());
            int n = e.getValue() == null ? 0 : e.getValue();
            if (n < 0 || n > 100_000) throw erreur(HttpStatus.BAD_REQUEST, "Nombre invalide pour la coupure de " + valeur + " F.");
            if (n > 0) billetage.put(e.getKey(), n);
            especes += (long) n * valeur;
        }
        Instant fin = Instant.now();
        Totaux t = totaux(s, fin, centrale);
        long attendu = s.getFondInitial() + t.especes() + t.directs() - t.sorties();
        long mobile = montant(demande.mobileDeclare(), "Mobile Money"), carte = montant(demande.carteDeclare(), "Carte"),
             virement = montant(demande.virementDeclare(), "Virement");
        long fondLaisse = montant(demande.fondLaisse(), "Fond laissé");
        if (fondLaisse > especes) throw erreur(HttpStatus.BAD_REQUEST, "Le fond laissé dans le tiroir dépasse les espèces comptées.");
        long ecart = especes - attendu;
        long ecartElec = (mobile - t.mobile()) + (carte - t.carte()) + (virement - t.virement());
        String justification = demande.justification() == null ? "" : demande.justification().strip();
        if ((ecart != 0 || mobile != t.mobile() || carte != t.carte() || virement != t.virement()) && justification.length() < 10)
            throw erreur(HttpStatus.BAD_REQUEST, "Il y a un écart : expliquez-le (10 caractères au moins) avant de clôturer.");
        if (justification.length() > 1000) throw erreur(HttpStatus.BAD_REQUEST, "Explication trop longue (1 000 caractères au maximum).");
        String signature = demande.signature();
        if (signature == null || !signature.startsWith("data:image/png;base64,") || signature.length() < 200)
            throw erreur(HttpStatus.BAD_REQUEST, "Signez la clôture dans le cadre prévu.");
        if (signature.length() > MAX_SIGNATURE) throw erreur(HttpStatus.BAD_REQUEST, "Signature trop lourde : effacez et signez de nouveau.");

        s.setBilletage(billetage);
        s.setEspecesComptees(especes);
        s.setMobileDeclare(mobile);
        s.setCarteDeclare(carte);
        s.setVirementDeclare(virement);
        s.setEncaisseEspeces(t.especes() + t.directs());
        s.setEncaisseMobile(t.mobile());
        s.setEncaisseCarte(t.carte());
        s.setEncaisseVirement(t.virement());
        s.setSortiesEspeces(t.sorties());
        s.setAttenduEspeces(attendu);
        s.setNombreRecus(t.recus());
        s.setNombreAnnules(t.annules());
        s.setJustification(justification.isEmpty() ? null : justification);
        s.setFondLaisse(fondLaisse);
        s.setSignatureCaissier(signature);
        s.setClotureLe(fin);
        s.setStatut(SessionCaisse.Statut.CLOTUREE);
        journal.tracer("CAISSE", s.getId(), "CAISSE_CLOTUREE", "Espèces comptées " + fcfa(especes) + ", attendues " + fcfa(attendu)
            + (ecart == 0 ? ", sans écart" : ", écart " + signe(ecart)) + (ecartElec == 0 ? "" : " ; écart électronique " + signe(ecartElec)));
        return vue(s, centrale, true);
    }

    @Transactional
    public VueSession viser(Long id, Visa demande, Utilisateur directeur, CaisseCentraleService centrale) {
        SessionCaisse s = sessions.verrouiller(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Session de caisse introuvable."));
        if (s.getStatut() == SessionCaisse.Statut.OUVERTE) throw erreur(HttpStatus.CONFLICT, "La caisse n’est pas encore clôturée.");
        if (s.getStatut() == SessionCaisse.Statut.VISEE) throw erreur(HttpStatus.CONFLICT, "Cette clôture est déjà visée.");
        String commentaire = demande == null || demande.commentaire() == null ? "" : demande.commentaire().strip();
        if (commentaire.length() > 1000) throw erreur(HttpStatus.BAD_REQUEST, "Commentaire trop long.");
        if ((s.ecartEspeces() != 0 || s.ecartElectronique() != 0) && commentaire.length() < 5)
            throw erreur(HttpStatus.BAD_REQUEST, "La clôture présente un écart : indiquez la suite donnée avant de viser.");
        s.setStatut(SessionCaisse.Statut.VISEE);
        s.setViseLe(Instant.now());
        s.setVisePar(directeur.getId());
        s.setViseParNom(JournalService.nom(directeur));
        s.setCommentaireVisa(commentaire.isEmpty() ? null : commentaire);
        journal.tracer("CAISSE", s.getId(), "CAISSE_VISEE", commentaire.isEmpty() ? "Clôture visée" : "Clôture visée : " + commentaire);
        return vue(s, centrale, true);
    }

    // ---------------------------------------------------------------- Consultation

    @Transactional(readOnly = true)
    public VueSession detail(Long id, Utilisateur moi, boolean direction, CaisseCentraleService centrale) {
        SessionCaisse s = sessions.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Session de caisse introuvable."));
        if (!direction && !s.getCaissierId().equals(moi.getId())) throw erreur(HttpStatus.FORBIDDEN, "Cette session est celle d’un autre caissier.");
        return vue(s, centrale, true);
    }

    @Transactional(readOnly = true)
    public Resume liste(LocalDate du, LocalDate au, Utilisateur moi, boolean direction, CaisseCentraleService centrale) {
        LocalDate fin = au == null ? LocalDate.now(BAMAKO) : au;
        LocalDate debut = du == null ? fin.minusDays(30) : du;
        if (debut.isAfter(fin)) throw erreur(HttpStatus.BAD_REQUEST, "La date de début est après la date de fin.");
        List<VueSession> liste = sessions.periode(debut.atStartOfDay(BAMAKO).toInstant(), fin.plusDays(1).atStartOfDay(BAMAKO).toInstant(),
                direction ? null : moi.getId()).stream().map(s -> vue(s, centrale, false)).toList();
        long encaisse = liste.stream().mapToLong(v -> v.encaisse().total()).sum();
        long ecart = liste.stream().filter(v -> !"OUVERTE".equals(v.statut())).mapToLong(VueSession::ecartEspeces).sum();
        int avecEcart = (int) liste.stream().filter(v -> !"OUVERTE".equals(v.statut()) && (v.ecartEspeces() != 0 || v.ecartElectronique() != 0)).count();
        return new Resume(debut, fin, liste.size(), (int) liste.stream().filter(v -> "OUVERTE".equals(v.statut())).count(),
                (int) liste.stream().filter(v -> "CLOTUREE".equals(v.statut())).count(), encaisse, ecart, avecEcart, liste);
    }

    /** Annuler un reçu d'une session clôturée : réservé à la direction. */
    @Transactional(readOnly = true)
    public void verifierAnnulation(RecuCaisse recu, boolean direction) {
        if (recu.getSessionId() == null || direction) return;
        sessions.findById(recu.getSessionId()).ifPresent(s -> {
            if (s.getStatut() != SessionCaisse.Statut.OUVERTE)
                throw erreur(HttpStatus.FORBIDDEN, "La caisse de ce reçu est clôturée : seule la direction peut encore l’annuler.");
        });
    }

    // ---------------------------------------------------------------- Calculs

    private Totaux totaux(SessionCaisse s, Instant fin, CaisseCentraleService centrale) {
        List<RecuCaisse> recus = sessions.recus(s.getId());
        long especes = 0, mobile = 0, carte = 0, virement = 0;
        int valides = 0, annules = 0;
        Set<Long> reglementsDesRecus = new HashSet<>();
        for (RecuCaisse r : recus) {
            r.getLignes().forEach(l -> { if (l.getSource() == SourceDu.VISITE && l.getReglementId() != null) reglementsDesRecus.add(l.getReglementId()); });
            if (r.getAnnuleLe() != null) { annules++; continue; }
            valides++;
            switch (r.getMode()) {
                case ESPECES -> especes += r.getTotal();
                case MOBILE_MONEY -> mobile += r.getTotal();
                case CARTE -> carte += r.getTotal();
                case VIREMENT -> virement += r.getTotal();
            }
        }
        long directs = 0;
        for (ReglementFacture r : sessions.reglementsDirects(s.getCaissierId(), s.getOuverteLe(), fin)) {
            if (reglementsDesRecus.contains(r.getId())) continue;
            switch (r.getMode()) {
                case ESPECES -> directs += r.getMontant();
                case MOBILE_MONEY -> mobile += r.getMontant();
                case CARTE -> carte += r.getMontant();
                case VIREMENT -> virement += r.getMontant();
            }
        }
        long sorties = sessions.sortiesEspeces(s.getCaissierId(), s.getOuverteLe(), fin);
        return new Totaux(especes, mobile, carte, virement, directs, sorties, valides, annules);
    }

    private VueSession vue(SessionCaisse s, CaisseCentraleService centrale, boolean avecRecus) {
        boolean ouverte = s.getStatut() == SessionCaisse.Statut.OUVERTE;
        Totaux t = ouverte ? totaux(s, Instant.now(), centrale)
            : new Totaux(s.getEncaisseEspeces(), s.getEncaisseMobile(), s.getEncaisseCarte(), s.getEncaisseVirement(), 0,
                s.getSortiesEspeces(), s.getNombreRecus(), s.getNombreAnnules());
        long attendu = ouverte ? s.getFondInitial() + t.especes() + t.directs() - t.sorties() : s.getAttenduEspeces();
        List<CaisseCentraleService.VueRecu> recus = avecRecus ? sessions.recus(s.getId()).stream().map(centrale::vueRecu).toList() : List.of();
        return new VueSession(s.getId(), s.getStatut().name(), s.getCaissierId(), s.getCaissierNom(), s.getOuverteLe(), s.getFondInitial(),
            s.isOuvertureAutomatique(), t, attendu, s.getClotureLe(), new LinkedHashMap<>(s.getBilletage()), s.getEspecesComptees(),
            s.getMobileDeclare(), s.getCarteDeclare(), s.getVirementDeclare(), ouverte ? 0 : s.ecartEspeces(), ouverte ? 0 : s.ecartElectronique(),
            s.getJustification(), s.getFondLaisse(), ouverte ? 0 : s.versement(), avecRecus ? s.getSignatureCaissier() : null,
            s.getViseLe(), s.getViseParNom(), s.getCommentaireVisa(), recus);
    }

    private static long montant(Long valeur, String champ) {
        if (valeur == null) return 0;
        if (valeur < 0 || valeur > MAX_MONTANT) throw erreur(HttpStatus.BAD_REQUEST, champ + " : montant invalide.");
        return valeur;
    }

    static String fcfa(long n) { return String.format(Locale.FRANCE, "%,d FCFA", n).replace('\u202f', ' ').replace('\u00a0', ' '); }
    private static String signe(long n) { return (n > 0 ? "+" : "−") + fcfa(Math.abs(n)); }
    private static ResponseStatusException erreur(HttpStatus statut, String message) { return new ResponseStatusException(statut, message); }
}
