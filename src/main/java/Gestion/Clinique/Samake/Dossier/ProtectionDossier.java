package Gestion.Clinique.Samake.Dossier;

import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.PatientRepository;
import Gestion.Clinique.Samake.Repository.TicketRepository;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import Gestion.Clinique.Samake.SecurityConfig.Permission;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Set;

/**
 * Secret médical : un dossier ne s'ouvre qu'après avoir retapé son mot de passe, et seulement pour le médecin
 * qui l'a ouvert le premier (le propriétaire) et les médecins qu'il a associés. L'ouverture donne un jeton
 * valable {@link #DUREE}, lié au compte et au patient, à renvoyer dans l'en-tête {@value #ENTETE}.
 */
@Service
public class ProtectionDossier {
    public static final String ENTETE = "X-Ouverture-Dossier";
    static final Duration DUREE = Duration.ofMinutes(30);
    private final AccesDossierRepository acces;
    private final JournalAccesDossierRepository journal;
    private final UtilisateurRepository utilisateurs;
    private final PatientRepository patients;
    private final PasswordEncoder encodeur;
    private final SecretKeySpec cle;
    /** Historique des prises en charge, pour aider à choisir le bon médecin. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private TicketRepository tickets;
    @org.springframework.beans.factory.annotation.Autowired
    private Gestion.Clinique.Samake.SecurityConfig.ConnexionLimiteur limiteur;

    public ProtectionDossier(AccesDossierRepository acces, JournalAccesDossierRepository journal,
                             UtilisateurRepository utilisateurs, PatientRepository patients,
                             PasswordEncoder encodeur, @Value("${keneyaso.jwt.secret}") String secret) {
        this.acces = acces;
        this.journal = journal;
        this.utilisateurs = utilisateurs;
        this.patients = patients;
        this.encodeur = encodeur;
        this.cle = new SecretKeySpec(("dossier:" + secret).getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    public record Ouverture(String jeton, Instant expireLe, boolean proprietaire) {}
    /** visites : nombre de fois où ce médecin a pris le patient en charge (tickets) ; derniereVisite : la plus récente. */
    public record Membre(Long id, String nom, String role, boolean proprietaire, Instant depuis,
                         String specialite, String service, long visites, Instant derniereVisite) {}
    public record Acces(boolean proprietaire, List<Membre> membres, List<Membre> medecinsDisponibles) {}

    @Transactional
    public Ouverture ouvrir(Long patientId, String motDePasse, Utilisateur moi) {
        verifierMedecin(moi);
        verifierMotDePasse(motDePasse, moi);
        verrouiller(patientId);
        if (!acces.existsByPatientId(patientId)) {
            acces.save(new AccesDossier(patientId, moi.getId(), true, moi.getId()));
            tracer(patientId, moi, moi.getId(), "PREMIERE_OUVERTURE");
        }
        AccesDossier a = acces.findByPatientIdAndUtilisateurId(patientId, moi.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Dossier protégé. Seuls " + proprietaire(patientId)
                        + " et les médecins qu’il associe peuvent l’ouvrir. Demandez-lui de vous associer au dossier."));
        Instant expire = Instant.now().plus(DUREE);
        return new Ouverture(signer(patientId, moi, expire.getEpochSecond()), expire, a.isProprietaire());
    }

    /** À appeler avant toute lecture ou écriture du dossier. */
    public void verifier(Long patientId, String jeton, Utilisateur moi) {
        verifierMedecin(moi);
        if (jeton == null || jeton.isBlank()) throw requis();
        String[] p = jeton.split("\\.");
        if (p.length != 4) throw requis();
        try {
            long patient = Long.parseLong(p[0]), compte = Long.parseLong(p[1]), expire = Long.parseLong(p[2]);
            boolean valide = patient == patientId && compte == moi.getId() && expire > Instant.now().getEpochSecond()
                    && MessageDigest.isEqual(signer(patient, moi, expire).getBytes(StandardCharsets.UTF_8), jeton.getBytes(StandardCharsets.UTF_8));
            if (!valide) throw requis();
        } catch (NumberFormatException e) {
            throw requis();
        }
        // Un médecin retiré du dossier perd l'accès tout de suite, même avec un jeton encore valable.
        if (acces.findByPatientIdAndUtilisateurId(patientId, moi.getId()).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Vous n’avez plus accès à ce dossier.");
        }
    }

    @Transactional(readOnly = true)
    public Acces consulter(Long patientId, String jeton, Utilisateur moi) {
        verifier(patientId, jeton, moi);
        return lireAcces(patientId, moi);
    }

    private Acces lireAcces(Long patientId, Utilisateur moi) {
        AccesDossier a = acces.findByPatientIdAndUtilisateurId(patientId, moi.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Vous n’avez pas accès à ce dossier."));
        List<AccesDossier> liste = acces.findByPatientIdOrderByProprietaireDescAjouteLeAsc(patientId);
        Set<Long> deja = new java.util.HashSet<>(liste.stream().map(AccesDossier::getUtilisateurId).toList());
        java.util.Map<Long, Object[]> visites = new java.util.HashMap<>();
        if (tickets != null) for (Object[] v : tickets.visitesParMedecin(patientId)) visites.put((Long) v[0], v);
        List<Membre> membres = liste.stream().map(x -> membre(x.getUtilisateurId(), x.isProprietaire(), x.getAjouteLe(), visites)).toList();
        // Les médecins qui ont déjà vu ce patient d'abord (les plus vus en tête), puis les autres par ordre alphabétique.
        List<Membre> disponibles = a.isProprietaire() ? utilisateurs.findAll().stream()
                .filter(u -> medecinHabilite(u) && !deja.contains(u.getId()))
                .map(u -> decrire(u, false, null, visites))
                .sorted(java.util.Comparator.comparingLong(Membre::visites).reversed().thenComparing(Membre::nom, String.CASE_INSENSITIVE_ORDER))
                .toList() : List.of();
        return new Acces(a.isProprietaire(), membres, disponibles);
    }

    @Transactional
    public Acces associer(Long patientId, Long medecinId, String jeton, Utilisateur moi) {
        verrouiller(patientId);
        verifier(patientId, jeton, moi);
        proprietaireSeulement(patientId, moi);
        Utilisateur m = medecinDestinataire(medecinId);
        if (acces.findByPatientIdAndUtilisateurId(patientId, m.getId()).isEmpty()) {
            acces.save(new AccesDossier(patientId, m.getId(), false, moi.getId()));
            tracer(patientId, moi, m.getId(), "ASSOCIER");
        }
        return lireAcces(patientId, moi);
    }

    @Transactional
    public Acces retirer(Long patientId, Long medecinId, String jeton, Utilisateur moi) {
        verrouiller(patientId);
        verifier(patientId, jeton, moi);
        proprietaireSeulement(patientId, moi);
        if (medecinId.equals(moi.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le propriétaire ne peut pas se retirer. Confiez d’abord le dossier à un autre médecin.");
        }
        acces.findByPatientIdAndUtilisateurId(patientId, medecinId).ifPresent(a -> {
            acces.delete(a);
            tracer(patientId, moi, medecinId, "RETIRER");
        });
        return lireAcces(patientId, moi);
    }

    /** Confier le dossier à un autre médecin : par son propriétaire, ou par l'administration (médecin parti). */
    @Transactional
    public void confier(Long patientId, Long medecinId, String jeton, String motDePasse, Utilisateur moi) {
        boolean admin = "ADMIN".equals(role(moi));
        if (admin) verifierMotDePasse(motDePasse, moi);
        verrouiller(patientId);
        AccesDossier actuel = acces.findByPatientIdOrderByProprietaireDescAjouteLeAsc(patientId).stream()
                .filter(AccesDossier::isProprietaire).findFirst().orElse(null);
        if (admin) {
            if (actuel != null && utilisateurs.findById(actuel.getUtilisateurId()).filter(ProtectionDossier::medecinHabilite).isPresent()) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Le médecin propriétaire peut encore confier ce dossier.");
            }
        } else {
            verifier(patientId, jeton, moi);
            proprietaireSeulement(patientId, moi);
        }
        Utilisateur m = medecinDestinataire(medecinId);
        if (actuel != null && actuel.getUtilisateurId().equals(m.getId())) return;
        if (actuel != null) {
            if (admin) acces.delete(actuel);
            else actuel.devenirProprietaire(false);
        }
        AccesDossier nouveau = acces.findByPatientIdAndUtilisateurId(patientId, m.getId())
                .orElseGet(() -> acces.save(new AccesDossier(patientId, m.getId(), false, moi.getId())));
        nouveau.devenirProprietaire(true);
        tracer(patientId, moi, m.getId(), admin ? "REPRISE_ADMIN" : "TRANSFERER");
    }

    private void proprietaireSeulement(Long patientId, Utilisateur moi) {
        boolean ok = acces.findByPatientIdAndUtilisateurId(patientId, moi.getId()).map(AccesDossier::isProprietaire).orElse(false);
        if (!ok) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Seul le médecin propriétaire du dossier peut gérer les médecins associés.");
    }

    private String proprietaire(Long patientId) {
        return acces.findByPatientIdOrderByProprietaireDescAjouteLeAsc(patientId).stream().filter(AccesDossier::isProprietaire)
                .findFirst().flatMap(a -> utilisateurs.findById(a.getUtilisateurId())).map(u -> "le Dr " + nom(u)).orElse("son médecin");
    }

    private Membre membre(Long id, boolean proprietaire, Instant depuis, java.util.Map<Long, Object[]> visites) {
        Utilisateur u = utilisateurs.findById(id).orElse(null);
        if (u == null) return new Membre(id, "Compte supprimé", null, proprietaire, depuis, null, null, 0, null);
        return decrire(u, proprietaire, depuis, visites);
    }

    private Membre decrire(Utilisateur u, boolean proprietaire, Instant depuis, java.util.Map<Long, Object[]> visites) {
        Object[] v = visites.get(u.getId());
        long nombre = v == null ? 0 : ((Number) v[1]).longValue();
        Instant derniere = v == null || v[2] == null ? null : ((java.util.Date) v[2]).toInstant();
        String service = u.getDepartement() == null ? null : u.getDepartement().getNom();
        String specialite = u.getSpecialite() == null || u.getSpecialite().isBlank() ? null : u.getSpecialite().strip();
        return new Membre(u.getId(), nom(u), role(u), proprietaire, depuis, specialite, service, nombre, derniere);
    }

    private void verrouiller(Long patientId) {
        patients.findForUpdateById(patientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Patient introuvable."));
    }

    private Utilisateur medecinDestinataire(Long id) {
        if (id != null) {
            var medecin = utilisateurs.findById(id).filter(ProtectionDossier::medecinHabilite);
            if (medecin.isPresent()) return medecin.get();
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choisissez un médecin habilité de la structure.");
    }

    private static boolean medecinHabilite(Utilisateur u) {
        return "MEDECIN".equals(role(u)) && u.isEnabled() && u.permissionsEffectives().contains(Permission.DOSSIER_READ.code());
    }

    private static void verifierMedecin(Utilisateur u) {
        if (!medecinHabilite(u)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Dossier réservé aux médecins habilités.");
    }

    private void verifierMotDePasse(String motDePasse, Utilisateur moi) {
        // Sur un poste laissé ouvert, on ne doit pas pouvoir deviner le mot de passe du médecin par essais répétés.
        String compte = String.valueOf(moi.getId());
        limiteur.verifier("dossier", compte, compte);
        if (motDePasse == null || motDePasse.isBlank() || moi.getPassword() == null || !encodeur.matches(motDePasse, moi.getPassword())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Mot de passe incorrect.");
        }
        limiteur.reussite("dossier", compte, compte);
    }

    private void tracer(Long patientId, Utilisateur auteur, Long medecinId, String action) {
        journal.save(new JournalAccesDossier(patientId, auteur.getId(), medecinId, action));
    }

    private static ResponseStatusException requis() {
        return new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED, "Dossier protégé : retapez votre mot de passe pour l’ouvrir.");
    }

    private static String role(Utilisateur u) { return u.getRoleType() == null ? "" : u.getRoleType().getNom(); }

    private static String nom(Utilisateur u) {
        return ((u.getPrenom() == null ? "" : u.getPrenom()) + " " + (u.getNom() == null ? "" : u.getNom())).trim();
    }

    private String signer(long patientId, Utilisateur compte, long expire) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(cle);
            String base = patientId + "." + compte.getId() + "." + expire;
            String contexte = base + ":" + compte.getTenantId() + ":" + compte.getPassword();
            return base + "." + Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(contexte.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
