package Gestion.Clinique.Samake;

import Gestion.Clinique.Samake.Repository.RoleRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCrypt;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Recette des autorisations au niveau de l'API : rôle × action × établissement.
 * Deux établissements fictifs, chacun avec ses comptes ; chaque ligne dit si l'action est permise (ni 401 ni 403)
 * ou refusée (401 ou 403). Les droits personnalisés et les interdictions strictes sont vérifiés aussi.
 */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:matrice;MODE=MySQL", "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop", "keneyaso.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
    "keneyaso.admin.email=", "keneyaso.admin.password="
})
@AutoConfigureMockMvc
@org.springframework.test.context.TestExecutionListeners(org.springframework.test.context.support.DependencyInjectionTestExecutionListener.class)
class MatriceRolesTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired RoleRepository roles;

    @DynamicPropertySource
    static void plateforme(DynamicPropertyRegistry p) {
        p.add("keneyaso.platform.email", () -> "plateforme-matrice@example.test");
        p.add("keneyaso.platform.password-hash", () -> BCrypt.hashpw("mot-de-passe-plateforme", BCrypt.gensalt(4)));
        p.add("keneyaso.platform.totp-secret", () -> PlatformWorkflowTest.SECRET);
    }

    private enum Attendu { PERMIS, REFUSE }
    private record Ligne(String role, HttpMethod methode, String chemin, String corps, Attendu attendu) {}

    @Test
    void chaqueRoleNeFaitQueCeQuiLuiEstPermisDansSonEtablissement() throws Exception {
        String plateforme = plateforme();
        String adminA = creerEtablissement(plateforme, "Clinique Matrice A", "direction-a@matrice.test");
        String adminB = creerEtablissement(plateforme, "Clinique Matrice B", "direction-b@matrice.test");
        long service = json.readTree(envoyer(adminA, post("/api/admin/departement/creer"), "{\"nom\":\"Soins\"}")).get("id").asLong();
        String medecin = personnel(adminA, service, "MEDECIN", "medecin", null);
        String laborantin = personnel(adminA, service, "LABORANTIN", "laborantin", null);
        String caissier = personnel(adminA, service, "CAISSIER", "caissier", null);
        // Droits personnalisés : l'administration accorde la maternité au médecin, mais l'interdiction stricte l'emporte.
        String medecinRestreint = personnel(adminA, service, "MEDECIN", "medecin-restreint",
                "[\"PATIENTS.READ\",\"DOSSIER.READ\",\"MATERNITE.READ\",\"LABORATOIRE.VALIDER\"]");
        // La direction peut accorder au médecin la saisie des résultats et les motifs de consultation.
        String medecinHabilite = personnel(adminA, service, "MEDECIN", "medecin-habilite",
                "[\"ACCUEIL.READ\",\"ACCUEIL.MOTIFS\",\"LABORATOIRE.READ\",\"LABORATOIRE.CREATE\",\"LABORATOIRE.UPDATE\"]");
        // Un patient de A, qui change son mot de passe provisoire pour obtenir sa session.
        JsonNode patientA = json.readTree(mvc.perform(multipart("/api/medecin/patients/ajouter")
                .param("nom", "Traore").param("prenom", "Mariam").param("phone", "70 11 22 33").param("email", "")
                .param("sexe", "Femme").param("adresse", "Bamako").param("age", "30").header("Authorization", adminA))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        String patient = patient(patientA.at("/accesPortail/identifiant").asText(), patientA.at("/accesPortail/motDePasse").asText());
        long idPatientA = patientA.get("id").asLong();

        Map<String, String> jetons = Map.of("ADMIN_A", adminA, "ADMIN_B", adminB, "MEDECIN", medecin, "LABORANTIN", laborantin,
                "CAISSIER", caissier, "MEDECIN_RESTREINT", medecinRestreint, "PATIENT", patient, "PLATEFORME", plateforme,
                "MEDECIN_HABILITE", medecinHabilite);
        String valider = "/api/laboratoire/demandes/999999/valider";
        List<Ligne> matrice = List.of(
            // Caisse
            new Ligne("CAISSIER", HttpMethod.GET, "/api/caisse/file", null, Attendu.PERMIS),
            new Ligne("MEDECIN", HttpMethod.GET, "/api/caisse/file", null, Attendu.REFUSE),
            new Ligne("LABORANTIN", HttpMethod.GET, "/api/caisse/file", null, Attendu.REFUSE),
            new Ligne("PATIENT", HttpMethod.GET, "/api/caisse/file", null, Attendu.REFUSE),
            // Consultations
            new Ligne("MEDECIN", HttpMethod.GET, "/api/medecin/Consultation/page", null, Attendu.PERMIS),
            new Ligne("CAISSIER", HttpMethod.GET, "/api/medecin/Consultation/page", null, Attendu.REFUSE),
            new Ligne("LABORANTIN", HttpMethod.GET, "/api/medecin/Consultation/page", null, Attendu.REFUSE),
            new Ligne("MEDECIN_RESTREINT", HttpMethod.GET, "/api/medecin/Consultation/page", null, Attendu.REFUSE),
            // Validation biologique : habilitation explicite du laborantin, ni l'admin, ni le médecin, même avec le droit coché
            new Ligne("LABORANTIN", HttpMethod.POST, valider, "{}", Attendu.PERMIS),
            new Ligne("ADMIN_A", HttpMethod.POST, valider, "{}", Attendu.REFUSE),
            new Ligne("MEDECIN", HttpMethod.POST, valider, "{}", Attendu.REFUSE),
            new Ligne("MEDECIN_RESTREINT", HttpMethod.POST, valider, "{}", Attendu.REFUSE),
            new Ligne("CAISSIER", HttpMethod.POST, valider, "{}", Attendu.REFUSE),
            // Saisie des résultats et motifs : pas pour le médecin par défaut, possible si la direction l'accorde
            new Ligne("MEDECIN", HttpMethod.POST, "/api/laboratoire/demandes/999999/saisir", "{}", Attendu.REFUSE),
            new Ligne("MEDECIN_HABILITE", HttpMethod.POST, "/api/laboratoire/demandes/999999/saisir", "{}", Attendu.PERMIS),
            new Ligne("MEDECIN", HttpMethod.POST, "/api/medecin/motifconsultation/Creer", "{\"nom\":\"Essai\",\"prix\":500}", Attendu.REFUSE),
            new Ligne("MEDECIN_HABILITE", HttpMethod.POST, "/api/medecin/motifconsultation/Creer", "{\"nom\":\"Essai médecin\",\"prix\":500}", Attendu.PERMIS),
            new Ligne("MEDECIN_HABILITE", HttpMethod.POST, valider, "{}", Attendu.REFUSE),
            // Maternité : jamais pour le médecin, même accordée à la main
            new Ligne("ADMIN_A", HttpMethod.GET, "/api/maternite/tableau", null, Attendu.PERMIS),
            new Ligne("MEDECIN", HttpMethod.GET, "/api/maternite/tableau", null, Attendu.REFUSE),
            new Ligne("MEDECIN_RESTREINT", HttpMethod.GET, "/api/maternite/tableau", null, Attendu.REFUSE),
            // Comptes du personnel
            new Ligne("ADMIN_A", HttpMethod.GET, "/api/admin/utilisateurs/page", null, Attendu.PERMIS),
            new Ligne("MEDECIN", HttpMethod.GET, "/api/admin/utilisateurs/page", null, Attendu.REFUSE),
            new Ligne("CAISSIER", HttpMethod.GET, "/api/admin/utilisateurs/page", null, Attendu.REFUSE),
            // Espace patient
            new Ligne("PATIENT", HttpMethod.GET, "/api/patient/session", null, Attendu.PERMIS),
            new Ligne("PATIENT", HttpMethod.GET, "/api/medecin/patients/page", null, Attendu.REFUSE),
            new Ligne("PATIENT", HttpMethod.GET, "/api/admin/utilisateurs/page", null, Attendu.REFUSE),
            // Administrateur plateforme : abonnements, jamais les données cliniques
            new Ligne("PLATEFORME", HttpMethod.GET, "/api/plateforme/structures", null, Attendu.PERMIS),
            new Ligne("PLATEFORME", HttpMethod.GET, "/api/medecin/patients/page", null, Attendu.REFUSE),
            new Ligne("PLATEFORME", HttpMethod.GET, "/api/caisse/file", null, Attendu.REFUSE),
            new Ligne("ADMIN_A", HttpMethod.GET, "/api/plateforme/structures", null, Attendu.REFUSE),
            // Dossier médical : jamais l'administration, ni un autre établissement
            new Ligne("ADMIN_A", HttpMethod.GET, "/api/dossiers/" + idPatientA, null, Attendu.REFUSE),
            new Ligne("ADMIN_B", HttpMethod.GET, "/api/dossiers/" + idPatientA, null, Attendu.REFUSE),
            new Ligne("CAISSIER", HttpMethod.GET, "/api/dossiers/" + idPatientA, null, Attendu.REFUSE));

        List<String> ecarts = new ArrayList<>();
        for (Ligne l : matrice) {
            MockHttpServletRequestBuilder r = request(l.methode(), l.chemin()).header("Authorization", jetons.get(l.role()));
            if (l.corps() != null) r.contentType(MediaType.APPLICATION_JSON).content(l.corps());
            int statut = mvc.perform(r).andReturn().getResponse().getStatus();
            boolean refuse = statut == 401 || statut == 403;
            if (refuse != (l.attendu() == Attendu.REFUSE))
                ecarts.add(l.role() + " " + l.methode() + " " + l.chemin() + " → " + statut + " (attendu " + l.attendu() + ")");
        }
        assertTrue(ecarts.isEmpty(), () -> ecarts.size() + " écart(s) :\n" + String.join("\n", ecarts));

        // Établissement B : la liste des patients ne montre jamais ceux de A.
        String listeB = mvc.perform(get("/api/medecin/patients/page").header("Authorization", adminB))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(!listeB.contains("Mariam"), listeB);
        String listeA = mvc.perform(get("/api/medecin/patients/page").header("Authorization", adminA))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(listeA.contains("Mariam"), listeA);
    }

    @Test
    void laCaisseAccueilleSansToucherAuDossierEtToutEstTrace() throws Exception {
        String plateforme = plateforme();
        String admin = creerEtablissement(plateforme, "Clinique Journal", "direction@journal.test");
        long service = json.readTree(envoyer(admin, post("/api/admin/departement/creer"), "{\"nom\":\"Caisse\"}")).get("id").asLong();
        String caissier = personnel(admin, service, "CAISSIER", "caisse-journal", null);
        long motif = json.readTree(envoyer(admin, post("/api/medecin/motifconsultation/Creer"), "{\"nom\":\"Consultation\",\"prix\":5000}")).get("id").asLong();

        // Le caissier inscrit le patient et crée son ticket…
        JsonNode p = json.readTree(mvc.perform(multipart("/api/medecin/patients/ajouter")
                .param("nom", "Keita").param("prenom", "Oumou").param("phone", "70 55 44 33").param("email", "")
                .param("sexe", "Femme").param("adresse", "Kati").param("age", "40").param("groupeSanguin", "O+")
                .header("Authorization", caissier))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        long patient = p.get("id").asLong();
        long ticket = json.readTree(envoyer(caissier, post("/api/receptionniste/ticket/Creer"),
            "{\"description\":\"Fièvre\",\"tel\":\"70554433\",\"patientId\":" + patient + ",\"motifConsultation\":{\"id\":" + motif + "}}")).get("id").asLong();
        // … corrige son identité, mais ne change pas le groupe sanguin (dossier médical)…
        mvc.perform(multipart(HttpMethod.PUT, "/api/medecin/patients/modifier/" + patient).header("Authorization", caissier)
                .param("nom", "Keita").param("prenom", "Oumou").param("phone", "76 00 11 22").param("email", "")
                .param("sexe", "Femme").param("adresse", "Bamako").param("age", "40").param("groupeSanguin", "AB-"))
            .andExpect(status().isOk());
        String fiche = mvc.perform(get("/api/medecin/patients/" + patient + "/identification").header("Authorization", admin))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(fiche.contains("76 00 11 22") && fiche.contains("O+") && !fiche.contains("AB-"), fiche);
        // … et ne consulte pas, n'ouvre pas le dossier.
        mvc.perform(post("/api/medecin/Consultation/ajouter").header("Authorization", caissier).contentType(MediaType.APPLICATION_JSON)
            .content("{\"ticketId\":" + ticket + ",\"note\":\"x\"}")).andExpect(status().isForbidden());
        mvc.perform(get("/api/dossiers/" + patient).header("Authorization", caissier)).andExpect(status().isForbidden());

        // Qui a fait quoi, et quand.
        String historique = mvc.perform(get("/api/journal/PATIENT/" + patient).header("Authorization", caissier))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(historique.contains("CREATION") && historique.contains("Téléphone : 70 55 44 33 → 76 00 11 22")
            && historique.contains("Adresse : Kati → Bamako") && historique.contains("caisse-journal") && historique.contains("CAISSIER")
            && !historique.contains("Groupe sanguin"), historique);
        String histTicket = mvc.perform(get("/api/journal/TICKET/" + ticket).header("Authorization", admin))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(histTicket.contains("Ticket créé"), histTicket);
        mvc.perform(get("/api/journal").header("Authorization", caissier)).andExpect(status().isForbidden());
        mvc.perform(get("/api/journal").header("Authorization", admin)).andExpect(status().isOk());
    }

    @Test
    void motDePasseOublieSansRevelerLesComptesEtRemisParLaDirection() throws Exception {
        String plateforme = plateforme();
        String admin = creerEtablissement(plateforme, "Clinique Oubli", "direction@oubli.test");
        long service = json.readTree(envoyer(admin, post("/api/admin/departement/creer"), "{\"nom\":\"Soins\"}")).get("id").asLong();
        String ancienneSession = personnel(admin, service, "MEDECIN", "medecin-oubli", null);

        String inconnu = mvc.perform(post("/api/auth/mot-de-passe-oublie").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifiant\":\"personne@nulle-part.test\"}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String connu = mvc.perform(post("/api/auth/mot-de-passe-oublie").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifiant\":\"medecin-oubli@matrice.test\"}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(inconnu.equals(connu), "La réponse ne doit pas révéler si le compte existe");

        JsonNode demandes = json.readTree(mvc.perform(get("/api/admin/mots-de-passe/demandes").header("Authorization", admin))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertTrue(demandes.size() == 1 && "medecin-oubli@matrice.test".equals(demandes.get(0).get("identifiant").asText()), () -> demandes + " / " + connu + " / " + debug(admin));
        long compte = demandes.get(0).get("utilisateurId").asLong();
        mvc.perform(get("/api/admin/mots-de-passe/demandes").header("Authorization", ancienneSession)).andExpect(status().isForbidden());

        String chemin = "/api/admin/utilisateurs/" + compte + "/mot-de-passe-provisoire";
        mvc.perform(post(chemin).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON).content("{\"identiteVerifiee\":false}"))
            .andExpect(status().isBadRequest());
        JsonNode remis = json.readTree(envoyer(admin, post(chemin), "{\"identiteVerifiee\":true}"));
        // L'ancienne session est fermée ; le provisoire ouvre une session qui doit d'abord changer le mot de passe.
        mvc.perform(get("/api/auth/permissions").header("Authorization", ancienneSession)).andExpect(status().isUnauthorized());
        String r = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", "medecin-oubli@matrice.test", "password", remis.get("motDePasse").asText()))))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(json.readTree(r).get("changementMotDePasse").asBoolean(), r);
        assertTrue(json.readTree(mvc.perform(get("/api/admin/mots-de-passe/demandes").header("Authorization", admin))
            .andReturn().getResponse().getContentAsString()).isEmpty());
        String journal = mvc.perform(get("/api/journal").param("objet", "COMPTE").header("Authorization", admin))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(journal.contains("MOT_DE_PASSE_OUBLIE") && journal.contains("identité vérifiée") && !journal.contains(remis.get("motDePasse").asText()), journal);
        // Un lien inventé ne sert à rien.
        mvc.perform(post("/api/auth/reinitialiser-mot-de-passe").contentType(MediaType.APPLICATION_JSON)
                .content("{\"jeton\":\"faux-jeton\",\"nouveauMotDePasse\":\"un-mot-de-passe-solide\"}")).andExpect(status().isBadRequest());
    }

    /** Établissement abonné à tous les modules, créé par la plateforme. */
    private String creerEtablissement(String plateforme, String nom, String email) throws Exception {
        mvc.perform(post("/api/plateforme/structures").header("Authorization", plateforme).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("nom", nom, "email", email, "password", "password-test-12345",
                    "modules", java.util.EnumSet.allOf(Gestion.Clinique.Samake.Model.ModuleStructure.class),
                    "jusquau", java.time.LocalDate.now().plusMonths(1).toString()))))
            .andExpect(status().is2xxSuccessful());
        return connexion(email, "password-test-12345");
    }

    private String personnel(String admin, long service, String role, String identifiant, String droits) throws Exception {
        var requete = multipart(HttpMethod.POST, "/api/admin/utilisateurs/ajouter").header("Authorization", admin)
            .param("nom", "Essai").param("prenom", identifiant).param("username", identifiant)
            .param("email", identifiant + "@matrice.test").param("phone", "70" + Math.abs(identifiant.hashCode() % 1_000_000))
            .param("sexe", "F").param("adresse", "Bamako").param("specialite", "")
            .param("roletypeId", roles.findByNom(role).orElseThrow().getId().toString())
            .param("departementId", String.valueOf(service)).param("motDePasse", "mot-de-passe-" + identifiant);
        if (droits != null) requete.param("permissions", droits);
        mvc.perform(requete).andExpect(status().isCreated());
        return connexion(identifiant + "@matrice.test", "mot-de-passe-" + identifiant);
    }

    private String patient(String identifiant, String provisoire) throws Exception {
        String jeton = connexion(identifiant, provisoire);
        String r = mvc.perform(put("/api/auth/mot-de-passe").header("Authorization", jeton).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("ancienMotDePasse", provisoire, "nouveauMotDePasse", "patiente-matrice-2026"))))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(r).get("token").asText();
    }

    private String debug(String admin) {
        try { return mvc.perform(get("/api/journal").header("Authorization", admin)).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8); }
        catch (Exception e) { return e.toString(); }
    }

    /** Un code à usage unique ne sert qu'une fois : la session de la plateforme est partagée entre les tests. */
    private static String sessionPlateforme;

    private String plateforme() throws Exception {
        if (sessionPlateforme != null) return sessionPlateforme;
        sessionPlateforme = connexionPlateforme();
        return sessionPlateforme;
    }

    private String connexionPlateforme() throws Exception {
        String r = mvc.perform(post("/api/auth/plateforme").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", "plateforme-matrice@example.test", "password", "mot-de-passe-plateforme",
                    "codeVerification", PlatformWorkflowTest.code(0)))))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(r).get("token").asText();
    }

    private String connexion(String email, String motDePasse) throws Exception {
        String r = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", motDePasse))))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(r).get("token").asText();
    }

    private String envoyer(String jeton, MockHttpServletRequestBuilder r, String corps) throws Exception {
        return mvc.perform(r.header("Authorization", jeton).contentType(MediaType.APPLICATION_JSON).content(corps))
            .andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
}
