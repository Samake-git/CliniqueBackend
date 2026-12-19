package Gestion.Clinique.Samake.Retour;

import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Retour.RetourStructure.Statut;
import Gestion.Clinique.Samake.Retour.RetourStructure.Type;
import Gestion.Clinique.Samake.Retour.RetourStructure.Urgence;
import Gestion.Clinique.Samake.Service.StructureAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;

/** Retours des structures : dépôt par le personnel, suivi par la structure, traitement et réponse par Keneyaso. */
@Service
@Transactional
@RequiredArgsConstructor
public class RetourService {
    /** Au plus 20 retours par personne et par jour : assez pour tout signaler, trop peu pour inonder la plateforme. */
    static final int MAX_PAR_JOUR = 20;
    private static final Pattern CONTACTS = Pattern.compile(
        "(?iu)[\\p{L}0-9.!#$%&'*+/=?^_`{|}~-]+@[\\p{L}0-9.-]+\\.[\\p{L}]{2,}"
        + "|(?<!\\d)(?:(?:\\+|00)?223[ .-]?)?(?:\\d{2}[ .-]?){3}\\d{2}(?!\\d)"
        + "|\\bKY-\\d{4}-\\d+\\b");
    static final List<String> MODULES = List.of("Général", "Accueil et tickets", "Patients", "Consultations", "Prescriptions", "Rendez-vous",
        "Caisse", "Laboratoire", "Pharmacie", "Hospitalisation", "Soins infirmiers", "Maternité", "Rééducation", "Assurances", "Dépenses",
        "Personnel et droits", "Abonnement", "Assistant", "Application mobile", "Impression", "Lenteur ou panne");

    public record Demande(Type type, String module, String titre, String description, Urgence urgence, String page) {}
    public record Reponse(Statut statut, String reponse) {}
    public record Vue(Long id, Long structureId, String structureNom, String auteurNom, String auteurRole, Type type, String module,
                      String titre, String description, Urgence urgence, String page, Statut statut, String reponse, String reponduPar,
                      Instant reponduLe, Instant creeLe, Instant misAJourLe, boolean reponseLue) {}
    public record Synthese(long nouveaux, long enCours, long resolus, long nonRetenus, List<Vue> retours) {}

    private final RetourRepository retours;
    private final StructureAccess structures;

    // ---------- Côté structure ----------

    public Vue deposer(Demande d, Utilisateur auteur) {
        long structureId = structureDe(auteur);
        if (d == null || d.type() == null) throw requete("Choisissez le type : problème, amélioration, question ou autre.");
        String titre = texte(masquerIdentifiants(d.titre()), 5, 140, "Donnez un titre court (5 à 140 caractères).");
        String description = texte(masquerIdentifiants(d.description()), 10, 3000, "Décrivez ce qui se passe (10 à 3000 caractères).");
        String module = d.module() == null || d.module().isBlank() ? "Général" : d.module().strip();
        if (!MODULES.contains(module)) module = "Général";
        if (retours.countByAuteurIdAndStructureIdAndCreeLeAfter(auteur.getId(), structureId, Instant.now().minus(Duration.ofDays(1))) >= MAX_PAR_JOUR)
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Vous avez déjà envoyé beaucoup de retours aujourd'hui. Réessayez demain.");
        Structure s = structures.current();
        RetourStructure r = new RetourStructure();
        r.setStructureId(structureId);
        r.setStructureNom(Objects.toString(s.getNom(), "Structure nº " + structureId));
        r.setAuteurId(auteur.getId());
        r.setAuteurNom(nom(auteur));
        r.setAuteurRole(auteur.getRoleType() == null ? null : auteur.getRoleType().getNom());
        r.setType(d.type());
        r.setModule(module);
        r.setTitre(titre);
        r.setDescription(description);
        r.setUrgence(d.urgence() == null ? Urgence.NORMALE : d.urgence());
        r.setPage(pagePourSupport(d.page()));
        Instant maintenant = Instant.now();
        r.setCreeLe(maintenant);
        r.setMisAJourLe(maintenant);
        return vue(retours.save(r));
    }

    /**
     * Masque les coordonnées et numéros de dossier reconnaissables. Les noms et informations médicales en texte
     * libre doivent être retirés par l'auteur lors de la prévisualisation.
     */
    public static String masquerIdentifiants(String texte) {
        return texte == null ? null : CONTACTS.matcher(texte).replaceAll("[masqué]");
    }

    private static String pagePourSupport(String page) {
        if (page == null || !page.startsWith("/")) return null;
        String chemin = page.split("[?#]", 2)[0];
        if (!chemin.matches("/[\\p{L}][\\p{L}0-9_-]*(?:/[^/]*)*")) return null;
        String rubrique = chemin.split("/", 3)[1];
        return rubrique.length() <= 80 ? "/" + rubrique : null;
    }

    /** La direction voit tous les retours de sa structure ; chacun voit les siens. */
    @Transactional(readOnly = true)
    public List<Vue> mesRetours(Utilisateur u) {
        long structureId = structureDe(u);
        List<RetourStructure> liste = admin(u) ? retours.findTop100ByStructureIdOrderByIdDesc(structureId)
            : retours.findTop100ByStructureIdAndAuteurIdOrderByIdDesc(structureId, u.getId());
        return liste.stream().map(RetourService::vue).toList();
    }

    /** Marque la réponse comme lue par la structure. */
    public Vue lu(long id, Utilisateur u) {
        RetourStructure r = retour(id);
        if (!Objects.equals(r.getStructureId(), structureDe(u)) || (!admin(u) && !Objects.equals(r.getAuteurId(), u.getId())))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Retour introuvable.");
        r.setReponseLue(true);
        return vue(r);
    }

    // ---------- Côté Keneyaso ----------

    @Transactional(readOnly = true)
    public Synthese tous(Statut statut) {
        List<RetourStructure> liste = statut == null ? retours.findTop300ByOrderByIdDesc() : retours.findTop300ByStatutOrderByIdDesc(statut);
        return new Synthese(retours.countByStatut(Statut.NOUVEAU), retours.countByStatut(Statut.EN_COURS), retours.countByStatut(Statut.RESOLU),
            retours.countByStatut(Statut.NON_RETENU), liste.stream().map(RetourService::vue).toList());
    }

    public Vue repondre(long id, Reponse d, String par) {
        RetourStructure r = retour(id);
        if (d == null || d.statut() == null) throw requete("Choisissez le nouveau statut.");
        String reponse = d.reponse() == null || d.reponse().isBlank() ? null : texte(d.reponse(), 2, 3000, "Réponse trop longue (3000 caractères au plus).");
        if ((d.statut() == Statut.RESOLU || d.statut() == Statut.NON_RETENU) && reponse == null && r.getReponse() == null)
            throw requete("Expliquez la décision à la structure avant de clore ce retour.");
        r.setStatut(d.statut());
        if (reponse != null) {
            r.setReponse(reponse);
            r.setReponduPar(par);
            r.setReponduLe(Instant.now());
            r.setReponseLue(false);
        }
        r.setMisAJourLe(Instant.now());
        return vue(r);
    }

    // ---------- Outils ----------

    private static long structureDe(Utilisateur u) {
        String role = u == null || u.getRoleType() == null ? null : u.getRoleType().getNom();
        if (u == null || u.getTenantId() == null || u.getTenantId() <= 0 || role == null || "PATIENT".equals(role))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Réservé au personnel d'une structure.");
        return u.getTenantId();
    }

    private static boolean admin(Utilisateur u) { return u.getRoleType() != null && "ADMIN".equals(u.getRoleType().getNom()); }

    private RetourStructure retour(long id) {
        return retours.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Retour introuvable."));
    }

    private static String nom(Utilisateur u) {
        String nom = (Objects.toString(u.getPrenom(), "") + " " + Objects.toString(u.getNom(), "")).strip();
        return nom.isEmpty() ? Objects.toString(u.getEmail(), "Personnel") : nom.substring(0, Math.min(160, nom.length()));
    }

    private static String texte(String v, int min, int max, String message) {
        String t = v == null ? "" : v.strip();
        if (t.length() < min || t.length() > max) throw requete(message);
        return t;
    }

    private static ResponseStatusException requete(String m) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, m); }

    static Vue vue(RetourStructure r) {
        return new Vue(r.getId(), r.getStructureId(), r.getStructureNom(), r.getAuteurNom(), r.getAuteurRole(), r.getType(), r.getModule(),
            r.getTitre(), r.getDescription(), r.getUrgence(), r.getPage(), r.getStatut(), r.getReponse(), r.getReponduPar(), r.getReponduLe(),
            r.getCreeLe(), r.getMisAJourLe(), r.isReponseLue());
    }
}
