package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Assistant.Dialogue.*;
import Gestion.Clinique.Samake.Assistant.EntityExtractor.Entites;
import Gestion.Clinique.Samake.Depense.Depense;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Model.Ticket;
import Gestion.Clinique.Samake.Repository.TicketRepository;
import Gestion.Clinique.Samake.Caisse.CaisseCentraleService;
import Gestion.Clinique.Samake.Caisse.CaisseCentraleService.PatientDu;
import Gestion.Clinique.Samake.DTO.PatientAccueil;
import Gestion.Clinique.Samake.Model.Analyse;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Service.LaboratoireService;
import Gestion.Clinique.Samake.Service.TicketService;
import Gestion.Clinique.Samake.Service.StructureAccess;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Suivi en lecture seule d'un ticket, d'une dépense, d'un impayé (caisse), d'une demande au laboratoire ou de l'abonnement. Chaque objet est relu dans la structure
 * courante (filtrage par structure de Hibernate) et le droit de lecture correspondant est vérifié : un numéro
 * d'une autre structure, ou d'un objet que le rôle ne peut pas voir, donne la même réponse « introuvable ».
 */
@Component
@RequiredArgsConstructor
public class ParcoursStatut implements Parcours {
    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final Gestion.Clinique.Samake.Numerotation.Numeros numeros;
    private final TicketRepository tickets;
    @PersistenceContext
    private EntityManager em;
    private final StructureAccess structures;
    private final CaisseCentraleService caisse;
    private final TicketService patients;

    /** « Qui doit encore ? », « impayé de Awa », « reste à payer »… */
    static final java.util.regex.Pattern IMPAYE = java.util.regex.Pattern.compile(
        "\\b(impaye\\w*|doi(t|vent)|dettes?|reste a payer|pas (encore )?paye\\w*|non paye\\w*|creances?|du par|combien .* (doit|reste))\\b");
    /** « résultat du labo de Moussa », « où en est l'analyse »… (sans « ticket » ni « dépense »). */
    static final java.util.regex.Pattern LABO = java.util.regex.Pattern.compile(
        "\\b(labo\\w*|analyses?|examens?|resultats?|prelevements?|bilans? (sanguin|biologique|de sante)|nfs|glycemie|goutte epaisse)\\b");
    private static final java.util.regex.Pattern MOTS_OUTILS = java.util.regex.Pattern.compile(
        "\\b(ou|en|est|sont|le|la|les|l|du|de|des|d|un|une|pour|a|au|aux|son|sa|ses|statut|etat|suivi|suivre|voir|retrouver|trouver|cherche\\w*|"
        + "impaye\\w*|doi(t|vent)|dette\\w*|reste|payer|paye\\w*|pas|encore|non|creances?|combien|qui|quoi|labo\\w*|analyses?|examens?|"
        + "resultats?|prelevements?|bilans?|demandes?|patiente?|malade|caisse|est ce que|il|elle|ce|que|t|on|me|moi|mon|ma|mes)\\b");

    @Override public Intention intention() { return Intention.CHECK_STATUS; }

    @Override public boolean autorise(Contexte u) { return true; }

    @Override public boolean sensible() { return false; }

    @Override
    public Reponse avancer(Session s, String texte, Entites e, Contexte u) {
        String attente = s.valeur("attente");
        Long numero = texte != null && texte.strip().matches("#?\\d{1,9}") ? Long.valueOf(texte.strip().replace("#", "")) : null;
        if (e != null && e.ticketId() != null || "ticket".equals(attente) && numero != null)
            return ticket(e != null && e.ticketId() != null ? e.ticketId() : numero, u);
        if (e != null && e.depenseId() != null || "depense".equals(attente) && numero != null)
            return e != null && e.depenseId() != null ? depense(e.depenseId(), e.depenseAnnee(), u) : depense(numero, null, u);
        String plat = TexteNormalise.plat(texte);
        if ("abonnement".equals(attente) || plat.contains("abonnement")) return abonnement(u);
        if ("impaye".equals(attente)) return impaye(s, termePatient(texte, e, true), u);
        if ("analyse".equals(attente)) return analyses(s, termePatient(texte, e, true), u);
        if (attente == null && IMPAYE.matcher(plat).find()) return impaye(s, termePatient(texte, e, false), u);
        if (attente == null && LABO.matcher(plat).find()) return analyses(s, termePatient(texte, e, false), u);
        if (attente != null) return question(s, attente);
        List<Option> options = new ArrayList<>();
        if (u.peut(ModuleStructure.ACCUEIL, "ACCUEIL.READ", "CAISSE.READ")) options.add(new Option("Un ticket", "ticket"));
        if (u.peut(ModuleStructure.ACCUEIL, "CAISSE.READ")) options.add(new Option("Un impayé à la caisse", "impaye"));
        if (u.peut(ModuleStructure.LABORATOIRE, "LABORATOIRE.READ")) options.add(new Option("Une demande au laboratoire", "analyse"));
        if (u.peut(null, "DEPENSES.READ")) options.add(new Option("Une dépense", "depense"));
        if (u.admin()) options.add(new Option("L'abonnement", "abonnement"));
        if (options.isEmpty()) return Reponse.simple(Etat.REFUSE, intention(), "Aucun suivi n'est accessible avec vos droits.");
        s.options = List.copyOf(options);
        s.champChoix = "objet";
        s.etape = Etape.CHOIX;
        return new Reponse(Etat.CHOIX, intention(), null, "Que voulez-vous suivre ?", s.vues(), null, Map.of(), null);
    }

    @Override
    public Reponse choisir(Session s, Option choisie, Contexte u) {
        String champ = s.champChoix;
        s.options = List.of();
        s.champChoix = null;
        s.etape = Etape.COLLECTE;
        if ("impaye".equals(champ) && choisie.valeur() instanceof PatientDu p) {
            if (!u.peut(ModuleStructure.ACCUEIL, "CAISSE.READ")) return Reponse.simple(Etat.REFUSE, intention(), "Vos droits ne permettent plus ce suivi.");
            return detteDe(p);
        }
        if ("analyse".equals(champ) && choisie.valeur() instanceof PatientAccueil p) return demandesDe(p, u);
        String objet = (String) choisie.valeur();
        if ("impaye".equals(objet)) return impaye(s, null, u);
        if ("analyse".equals(objet)) return analyses(s, null, u);
        if ("abonnement".equals(objet)) return abonnement(u);
        if ("ticket".equals(objet) && !u.peut(ModuleStructure.ACCUEIL, "ACCUEIL.READ", "CAISSE.READ")
            || "depense".equals(objet) && !u.peut(null, "DEPENSES.READ"))
            return Reponse.simple(Etat.REFUSE, intention(), "Vos droits ne permettent plus ce suivi.");
        s.valeurs.put("attente", objet);
        return question(s, objet);
    }

    /** Nom, téléphone ou nº de dossier du patient visé ; en réponse à une question, le texte entier sert de recherche. */
    static String termePatient(String texte, Entites e, boolean reponseDirecte) {
        if (e != null && e.numeroDossier() != null) return e.numeroDossier();
        if (e != null && e.telephone() != null) return e.telephone();
        String reste = MOTS_OUTILS.matcher(TexteNormalise.plat(texte == null ? "" : texte)).replaceAll(" ").replaceAll("[^a-z0-9 -]", " ")
            .replaceAll("\\s+", " ").strip();
        if (reste.length() >= 2) return reste;
        if (e != null && e.nomPersonne() != null) return e.nomPersonne();
        return reponseDirecte && texte != null && texte.strip().length() >= 2 ? texte.strip() : null;
    }

    // ---------------------------------------------------------------- impayés (caisse)
    private Reponse impaye(Session s, String terme, Contexte u) {
        if (!u.peut(ModuleStructure.ACCUEIL, "CAISSE.READ"))
            return Reponse.simple(Etat.REFUSE, intention(), "Votre rôle ne permet pas de consulter les impayés de la caisse.");
        s.valeurs.remove("attente");
        if (terme == null) {
            var file = caisse.file("", CaisseCentraleService.Ordre.ANCIEN, null, 100);
            if (file.patients().isEmpty())
                return new Reponse(Etat.TERMINE, intention(), null, "Personne ne doit d'argent à la caisse : tout est réglé.", List.of(), null, Map.of(), "/caisse");
            PatientDu premier = file.patients().get(0);
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("patients", file.nombre());
            r.put("montant", file.totalDu());
            s.valeurs.put("attente", "impaye");
            return new Reponse(Etat.QUESTION, intention(), null, file.nombre() + " patient(s) doivent " + fcfa(file.totalDu())
                + " au total. Le plus ancien : " + premier.patient().nom() + " (" + fcfa(premier.total()) + "). "
                + "Pour un patient précis, donnez son nom, son téléphone ou son numéro de dossier.", List.of(), null, r, "/caisse");
        }
        List<PatientDu> trouves = caisse.file(terme).patients();
        if (trouves.isEmpty())
            return new Reponse(Etat.TERMINE, intention(), null, "Aucun impayé pour « " + terme + " ».", List.of(), null, Map.of(), "/caisse");
        if (trouves.size() == 1) return detteDe(trouves.get(0));
        if (trouves.size() > 8) {
            s.valeurs.put("attente", "impaye");
            return Reponse.simple(Etat.QUESTION, intention(), trouves.size() + " patients correspondent. Précisez avec le numéro de dossier ou le téléphone.");
        }
        s.options = trouves.stream().map(p -> new Option(p.patient().nom()
            + (p.patient().numeroDossier() == null ? "" : " · " + p.patient().numeroDossier()) + " · " + fcfa(p.total()), (Object) p)).toList();
        s.champChoix = "impaye";
        s.etape = Etape.CHOIX;
        return new Reponse(Etat.CHOIX, intention(), null, "Plusieurs patients correspondent. Lequel ?", s.vues(), null, Map.of(), null);
    }

    private Reponse detteDe(PatientDu p) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("patient", p.patient().nom());
        if (p.patient().numeroDossier() != null) r.put("dossier", p.patient().numeroDossier());
        r.put("montant", p.total());
        r.put("services", String.join(", ", p.services()));
        String depuis = p.depuis() == null ? "" : ", depuis le " + JOUR.format(p.depuis().atZone(EntityExtractor.BAMAKO));
        return new Reponse(Etat.TERMINE, intention(), null, p.patient().nom() + " doit " + fcfa(p.total()) + " (" + String.join(", ", p.services())
            + ")" + depuis + ".", List.of(), null, r, "/caisse?patient=" + p.patient().id());
    }

    // ---------------------------------------------------------------- demandes au laboratoire
    private Reponse analyses(Session s, String terme, Contexte u) {
        if (!u.peut(ModuleStructure.LABORATOIRE, "LABORATOIRE.READ"))
            return Reponse.simple(Etat.REFUSE, intention(), "Votre rôle ne permet pas de consulter le laboratoire.");
        if (terme == null) {
            s.valeurs.put("attente", "analyse");
            return Reponse.simple(Etat.QUESTION, intention(), "Pour quel patient ? Donnez son nom, son numéro de dossier (KY-…) ou son téléphone.");
        }
        s.valeurs.remove("attente");
        List<PatientAccueil> trouves = patients.rechercherPatients(terme);
        if (trouves.isEmpty()) return Reponse.simple(Etat.TERMINE, intention(), "Aucun patient trouvé pour « " + terme + " ».");
        if (trouves.size() == 1) return demandesDe(trouves.get(0), u);
        s.options = trouves.stream().limit(8).map(p -> new Option(ParcoursConsultation.libelle(p), (Object) p)).toList();
        s.champChoix = "analyse";
        s.etape = Etape.CHOIX;
        return new Reponse(Etat.CHOIX, intention(), null, "Plusieurs patients correspondent. Lequel ?", s.vues(), null, Map.of(), null);
    }

    private Reponse demandesDe(PatientAccueil p, Contexte u) {
        if (!u.peut(ModuleStructure.LABORATOIRE, "LABORATOIRE.READ"))
            return Reponse.simple(Etat.REFUSE, intention(), "Vos droits ne permettent plus ce suivi.");
        Utilisateur lecteur = em.find(Utilisateur.class, u.utilisateurId());
        boolean seulesLesMiennes = LaboratoireService.prescripteurSeul(lecteur) != null;
        List<Analyse> visibles = em.createQuery("select a from Analyse a left join fetch a.typeAnalyse where a.patient.id = :p and a.etape is not null order by a.id desc", Analyse.class)
            .setParameter("p", p.id()).setMaxResults(40).getResultList().stream()
            .filter(a -> LaboratoireService.peutLireAnalyse(a, lecteur)).limit(5).toList();
        String nom = ParcoursConsultation.libelle(p);
        if (visibles.isEmpty()) return Reponse.simple(Etat.TERMINE, intention(), seulesLesMiennes
            ? "Vous n'avez fait aucune demande au laboratoire pour " + nom + "." : "Aucune demande au laboratoire pour " + nom + ".");
        StringBuilder m = new StringBuilder(nom).append(" : ");
        List<String> lignes = new ArrayList<>();
        for (Analyse a : visibles) {
            String quoi = a.getTypeAnalyse() != null && a.getTypeAnalyse().getNom() != null ? a.getTypeAnalyse().getNom() : "Demande n° " + a.getNumero();
            String quand = a.getDemandeLe() == null ? "" : " (demandée le " + JOUR.format(a.getDemandeLe().atZone(EntityExtractor.BAMAKO)) + ")";
            lignes.add(quoi + " : " + etape(a.getEtape()) + quand);
        }
        m.append(String.join(" ; ", lignes)).append('.');
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("patient", nom);
        r.put("demandeId", visibles.get(0).getId());
        r.put("etat", etape(visibles.get(0).getEtape()));
        // Le médecin n'a pas d'écran laboratoire : il ouvre le compte rendu de la consultation, prêt à imprimer.
        Analyse derniere = visibles.get(0);
        String lien = seulesLesMiennes && derniere.getConsultation() != null
            ? "/laboratoire/comptes-rendus/" + derniere.getConsultation().getId() : "/laboratoire?demande=" + derniere.getId();
        return new Reponse(Etat.TERMINE, intention(), null, m.toString(), List.of(), null, r, lien);
    }

    private static String etape(Analyse.Etape e) {
        return switch (e) {
            case DEMANDEE -> "à prélever";
            case PRELEVEE -> "prélevée, en cours d'analyse";
            case A_VALIDER -> "résultat en validation";
            case VALIDEE -> "résultat validé";
            case ANNULEE -> "annulée";
        };
    }

    private static String fcfa(long montant) { return String.format(java.util.Locale.FRANCE, "%,d FCFA", montant).replace('\u202f', ' ').replace('\u00a0', ' '); }

    private Reponse question(Session s, String objet) {
        return Reponse.simple(Etat.QUESTION, intention(), "ticket".equals(objet)
            ? "Quel est le numéro du ticket ?" : "Quel est le numéro de la dépense (par exemple DEP-2026-00012) ?");
    }

    private Reponse ticket(long numero, Contexte u) {
        if (!u.peut(ModuleStructure.ACCUEIL, "ACCUEIL.READ", "CAISSE.READ"))
            return Reponse.simple(Etat.REFUSE, intention(), "Votre rôle ne permet pas de consulter les tickets.");
        Ticket t = lire(() -> tickets.findFirstByNumero(numero).orElse(null));
        if (t == null) return Reponse.simple(Etat.TERMINE, intention(), "Ticket n° " + numero + " introuvable dans votre structure.");
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("ticketId", t.getId());
        r.put("ticketNumero", t.getNumero());
        r.put("etat", t.getEtat());
        r.put("paye", t.isEstPaye());
        String date = t.getDateCreation() == null ? "" : " du " + JOUR.format(t.getDateCreation().toInstant().atZone(EntityExtractor.BAMAKO));
        return new Reponse(Etat.TERMINE, intention(), null, "Ticket n° " + t.getNumero() + date + " : " + Gestion.Clinique.Samake.Model.EtatTicket.libelle(t.getEtat())
            + ", " + (t.isEstPaye() ? "payé." : "pas encore payé."), List.of(), null, r, "/tickets");
    }

    private Reponse depense(long numero, Integer annee, Contexte u) {
        if (!u.peut(null, "DEPENSES.READ"))
            return Reponse.simple(Etat.REFUSE, intention(), "Votre rôle ne permet pas de consulter les dépenses.");
        Depense d = lire(() -> { Long id = numeros.depense(numero, annee); return id == null ? null : em.find(Depense.class, id); });
        if (d == null) return Reponse.simple(Etat.TERMINE, intention(), "Dépense introuvable dans votre structure.");
        String statut = switch (d.getStatut()) {
            case A_VALIDER -> "en attente de validation";
            case VALIDEE -> "validée, en attente de paiement";
            case PAYEE -> "payée";
            case REJETEE -> "rejetée" + (d.getMotifRejet() == null ? "" : " (" + d.getMotifRejet() + ")");
            case ANNULEE -> "annulée";
        };
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("numero", d.numero());
        r.put("statut", d.getStatut().name());
        r.put("montant", d.getMontant());
        return new Reponse(Etat.TERMINE, intention(), null, d.numero() + " (" + d.getMontant() + " FCFA) : " + statut + ".",
            List.of(), null, r, "/depenses?depense=" + d.getId());
    }

    /** Un identifiant d'une autre structure fait échouer la lecture (filtrage Hibernate) : même réponse qu'un objet absent. */
    private static <T> T lire(java.util.function.Supplier<T> lecture) {
        try {
            return lecture.get();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private Reponse abonnement(Contexte u) {
        if (!u.admin()) return Reponse.simple(Etat.REFUSE, intention(), "Le suivi de l'abonnement est réservé à la direction.");
        Structure s = structures.current();
        boolean actif = s.moduleActif(null);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("actif", actif);
        if (s.getAbonnementJusquau() != null) r.put("jusquau", s.getAbonnementJusquau().toString());
        String message = actif
            ? "Abonnement actif" + (s.getAbonnementJusquau() == null ? "." : " jusqu'au " + JOUR.format(s.getAbonnementJusquau()) + ".")
            : "L'abonnement n'est pas actif : les modules payants sont suspendus.";
        return new Reponse(Etat.TERMINE, intention(), null, message, List.of(), null, r, "/abonnement");
    }
}
