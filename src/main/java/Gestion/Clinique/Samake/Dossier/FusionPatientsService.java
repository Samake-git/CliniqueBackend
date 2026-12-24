package Gestion.Clinique.Samake.Dossier;

import Gestion.Clinique.Samake.Journal.JournalService;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Repository.PatientRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.util.*;
import java.util.function.Function;


/**
 * Fusion de deux fiches d'un même patient enregistré deux fois.
 * Tout ce qui est rattaché à la fiche en double (tickets, consultations, analyses, ordonnances, caisse, séjours,
 * grossesses, vaccins, dossier médical…) passe sur la fiche gardée ; les champs vides de la fiche gardée sont
 * complétés ; puis la fiche en double est supprimée. Tout se fait dans une seule transaction : au moindre
 * problème, rien n'est modifié. L'opération est tracée dans le journal d'activité.
 */
@Service
public class FusionPatientsService {

    /** Colonnes qui désignent le compte d'une personne, en plus des colonnes patient_id. */
    private static final Map<String, String> AUTRES_REFERENCES = Map.of(
            "paiement", "utilisateur_id",
            "ticket", "created_by_user_id");
    /** Données propres au compte du doublon, supprimées avec lui (droits, demandes de mot de passe, requêtes rejouées). */
    private static final List<String[]> DONNEES_DU_COMPTE = List.of(
            new String[]{"utilisateur_permission", "utilisateur_id"},
            new String[]{"demande_mot_de_passe", "utilisateur_id"},
            new String[]{"requete_idempotente", "utilisateur_id"});

    private final PatientRepository patients;
    private final JdbcTemplate jdbc;
    private final JournalService journal;
    @PersistenceContext
    private EntityManager em;

    public FusionPatientsService(PatientRepository patients, JdbcTemplate jdbc, JournalService journal) {
        this.patients = patients;
        this.jdbc = jdbc;
        this.journal = journal;
    }

    public record Fiche(Long id, String numeroDossier, String nom, String prenom, String sexe, String dateNaissance, String telephone,
                        String adresse, String groupeSanguin, String profession, String contactUrgence) {}
    public record Element(String libelle, long nombre) {}
    public record Apercu(Fiche garder, Fiche doublon, List<Element> aDeplacer, List<String> completes, List<String> blocages) {}
    public record Resultat(Fiche patient, long elementsDeplaces, String message) {}

    @Transactional(readOnly = true)
    public Apercu apercu(Long garderId, Long doublonId) {
        Patient garder = charger(garderId), doublon = charger(doublonId);
        verifierDistincts(garder, doublon);
        Map<String, Long> comptes = compter(doublonId);
        List<Element> elements = comptes.entrySet().stream().filter(e -> e.getValue() > 0)
                .map(e -> new Element(libelle(e.getKey()), e.getValue())).toList();
        return new Apercu(fiche(garder), fiche(doublon), elements, champsACompleter(garder, doublon).keySet().stream().toList(), blocages(garderId, doublonId));
    }

    @Transactional
    public Resultat fusionner(Long garderId, Long doublonId, String motif) {
        if (motif == null || motif.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indiquez pourquoi ces deux fiches sont fusionnées.");
        Patient garder = charger(garderId), doublon = charger(doublonId);
        verifierDistincts(garder, doublon);
        List<String> blocages = blocages(garderId, doublonId);
        if (!blocages.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, String.join(" ", blocages));

        String numeroDoublon = doublon.getNumeroDossier();
        String nomDoublon = doublon.getPrenom() + " " + doublon.getNom();
        Map<String, Runnable> completes = champsACompleter(garder, doublon);
        completes.values().forEach(Runnable::run);
        // Libère le téléphone et l'identifiant du doublon avant de les garder sur la fiche conservée.
        em.flush();
        em.clear();

        long deplaces = 0;
        try {
            // Accès au dossier : un médecin qui avait déjà accès aux deux fiches ne garde qu'une autorisation.
            jdbc.update("delete from acces_dossier where patient_id = ? and utilisateur_id in (select utilisateur_id from acces_dossier where patient_id = ?)",
                    doublonId, garderId);
            for (Reference r : references())
                deplaces += jdbc.update("update " + r.table() + " set " + r.colonne() + " = ? where " + r.colonne() + " = ?", garderId, doublonId);
            for (String[] t : DONNEES_DU_COMPTE)
                if (existe(t[0])) jdbc.update("delete from " + quote(t[0]) + " where " + t[1] + " = ?", doublonId);
            if (existe("journal_assistant")) jdbc.update("update journal_assistant set utilisateur_id = null where utilisateur_id = ?", doublonId);
            jdbc.update("delete from patient where id = ?", doublonId);
            jdbc.update("delete from utilisateur where id = ?", doublonId);
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Fusion impossible : une donnée de la fiche en double n'a pas pu être rattachée. Rien n'a été modifié.", e);
        }
        em.clear();

        Patient final_ = charger(garderId);
        String detail = "Fiche " + (numeroDoublon == null ? "n° " + doublonId : numeroDoublon) + " (" + nomDoublon + ") fusionnée dans celle-ci : "
                + deplaces + " élément(s) rattaché(s)" + (completes.isEmpty() ? "" : ", complété : " + String.join(", ", completes.keySet()))
                + ". Motif : " + motif.trim();
        journal.tracer(JournalService.PATIENT, garderId, "FUSION", detail);
        return new Resultat(fiche(final_), deplaces, "Les deux fiches sont fusionnées : " + deplaces + " élément(s) rattaché(s) au dossier "
                + (final_.getNumeroDossier() == null ? "" : final_.getNumeroDossier()) + ".");
    }

    private Patient charger(Long id) {
        if (id == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choisissez les deux fiches.");
        return patients.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Fiche patient introuvable."));
    }

    private static void verifierDistincts(Patient a, Patient b) {
        if (Objects.equals(a.getId(), b.getId()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choisissez deux fiches différentes.");
    }

    /** Situations où réunir les fiches créerait une incohérence : il faut d'abord les régler. */
    private List<String> blocages(Long garderId, Long doublonId) {
        List<String> liste = new ArrayList<>();
        if (existe("grossesse") && compte("select count(*) from grossesse where statut = 'EN_COURS' and patient_id in (?, ?)", garderId, doublonId) > 1)
            liste.add("Les deux fiches ont une grossesse en cours : clôturez ou interrompez celle ouverte par erreur avant de fusionner.");
        if (existe("sejour_hospitalisation") && compte("select count(*) from sejour_hospitalisation where sortie_le is null and patient_id in (?, ?)", garderId, doublonId) > 1)
            liste.add("Le patient est hospitalisé sur les deux fiches : faites sortir le séjour ouvert par erreur avant de fusionner.");
        return liste;
    }

    private long compte(String sql, Object... args) {
        Long n = jdbc.queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }

    private Map<String, Long> compter(Long doublonId) {
        Map<String, Long> comptes = new TreeMap<>();
        for (Reference r : references())
            comptes.merge(r.cle(), compte("select count(*) from " + r.table() + " where " + r.colonne() + " = ?", doublonId), Long::sum);
        return comptes;
    }

    /** Une colonne qui désigne la personne : table (citée si besoin) et nom de colonne. */
    private record Reference(String table, String colonne) {
        String cle() { return colonne.equalsIgnoreCase("patient_id") ? table : table + "." + colonne; }
    }

    /** Toutes les colonnes patient_id de la base (lues dans le schéma : une nouvelle table est prise en compte d'office). */
    private List<Reference> references() {
        Map<String, Reference> refs = new LinkedHashMap<>();
        jdbc.execute((ConnectionCallback<Void>) c -> {
            DatabaseMetaData meta = c.getMetaData();
            for (String nom : List.of("patient_id", "PATIENT_ID")) {
                try (ResultSet rs = meta.getColumns(c.getCatalog(), c.getSchema(), null, nom)) {
                    while (rs.next()) {
                        String table = rs.getString("TABLE_NAME");
                        if (table.equalsIgnoreCase("patient")) continue;
                        Reference r = new Reference(quote(table), rs.getString("COLUMN_NAME"));
                        refs.putIfAbsent(r.cle().toLowerCase(), r);
                    }
                }
            }
            return null;
        });
        AUTRES_REFERENCES.forEach((table, colonne) -> {
            if (existe(table)) { Reference r = new Reference(table, colonne); refs.putIfAbsent(r.cle(), r); }
        });
        return new ArrayList<>(refs.values());
    }

    private boolean existe(String table) {
        return Boolean.TRUE.equals(jdbc.execute((ConnectionCallback<Boolean>) c -> {
            DatabaseMetaData meta = c.getMetaData();
            for (String nom : List.of(table, table.toUpperCase()))
                try (ResultSet rs = meta.getTables(c.getCatalog(), c.getSchema(), nom, null)) { if (rs.next()) return true; }
            return false;
        }));
    }

    /** Nom de table cité tel qu'il est dans la base (« Analyse » a une majuscule). */
    private static String quote(String table) {
        return table.equals(table.toLowerCase()) || table.equals(table.toUpperCase()) ? table : "\"" + table + "\"";
    }

    private static final Map<String, String> LIBELLES = Map.ofEntries(
            Map.entry("ticket", "Tickets"), Map.entry("analyse", "Analyses"), Map.entry("consultation", "Consultations"), Map.entry("\"Analyse\"", "Analyses"),
            Map.entry("prescription", "Ordonnances"), Map.entry("document_medical", "Certificats et courriers"), Map.entry("prestation_caisse", "Actes facturés"), Map.entry("recu_caisse", "Reçus de caisse"),
            Map.entry("sejour_hospitalisation", "Séjours d'hospitalisation"), Map.entry("grossesse", "Grossesses"),
            Map.entry("grossesse_anterieure", "Grossesses antérieures"), Map.entry("consultation_pf", "Consultations de planification familiale"),
            Map.entry("dose_vaccin", "Vaccins"), Map.entry("relance_vaccination", "Relances de vaccination"), Map.entry("dossier_allergie", "Allergies"),
            Map.entry("dossier_antecedent", "Antécédents"), Map.entry("dossier_diagnostic", "Diagnostics"), Map.entry("rendez_vous", "Rendez-vous"),
            Map.entry("programme_reeducation", "Programmes de rééducation"), Map.entry("prescription_reeducation", "Prescriptions de rééducation"),
            Map.entry("couverture_assurance", "Couvertures d'assurance"), Map.entry("nouveau_ne", "Naissances"),
            Map.entry("rapport_laboratoire", "Comptes rendus de laboratoire"), Map.entry("acces_dossier", "Accès au dossier"),
            Map.entry("journal_acces_dossier", "Historique d'accès au dossier"), Map.entry("paiement.utilisateur_id", "Paiements"), Map.entry("ticket.created_by_user_id", "Tickets créés depuis le portail"));

    private static String libelle(String table) {
        return LIBELLES.getOrDefault(table, LIBELLES.getOrDefault(table.toLowerCase(), table.replace("\"", "").replace('_', ' ')));
    }

    /** Champs vides de la fiche gardée que la fiche en double peut compléter (libellé → action). */
    private static Map<String, Runnable> champsACompleter(Patient g, Patient d) {
        Map<String, Runnable> m = new LinkedHashMap<>();
        completer(m, "téléphone", g, d, Patient::getPhone, g::setPhone);
        completer(m, "adresse", g, d, Patient::getAdresse, g::setAdresse);
        completer(m, "date de naissance", g, d, p -> p.getDateNaissance(), v -> { g.setDateNaissance(v); g.setDateNaissanceEstimee(d.getDateNaissanceEstimee()); });
        completer(m, "groupe sanguin", g, d, p -> "INCONNU".equalsIgnoreCase(p.getGroupeSanguin()) ? null : p.getGroupeSanguin(), g::setGroupeSanguin);
        completer(m, "profession", g, d, Patient::getProfession, g::setProfession);
        completer(m, "personne à prévenir", g, d, Patient::getContactUrgenceNom, v -> {
            g.setContactUrgenceNom(v); g.setContactUrgenceTelephone(d.getContactUrgenceTelephone()); g.setContactUrgenceLien(d.getContactUrgenceLien()); });
        completer(m, "poids", g, d, Patient::getPoids, g::setPoids);
        return m;
    }

    private static <T> void completer(Map<String, Runnable> m, String libelle, Patient g, Patient d, Function<Patient, T> lire,
                                      java.util.function.Consumer<T> ecrire) {
        T actuel = lire.apply(g), autre = lire.apply(d);
        if (vide(actuel) && !vide(autre)) m.put(libelle, () -> ecrire.accept(autre));
    }

    private static boolean vide(Object v) { return v == null || (v instanceof String s && s.isBlank()); }

    private static Fiche fiche(Patient p) {
        return new Fiche(p.getId(), p.getNumeroDossier(), p.getNom(), p.getPrenom(), p.getSexe(),
                p.getDateNaissance() == null ? null : p.getDateNaissance().toString(), p.getPhone(), p.getAdresse(),
                p.getGroupeSanguin(), p.getProfession(), p.getContactUrgenceNom());
    }
}
