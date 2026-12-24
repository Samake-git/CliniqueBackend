package Gestion.Clinique.Samake;

import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.RoleRepository;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Ordonnance conforme : saisie en une étape, contrôles allergie/doublon/poids, PDF, droits. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:keneyaso-ordonnance;MODE=MySQL",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "keneyaso.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "keneyaso.admin.email=admin-ordonnance@example.test",
        "keneyaso.admin.password=test-admin-password",
        "keneyaso.mail.enabled=false"
})
@AutoConfigureMockMvc
@org.springframework.test.context.TestExecutionListeners(org.springframework.test.context.support.DependencyInjectionTestExecutionListener.class)
class OrdonnanceTest {
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private RoleRepository roles;
    @Autowired private UtilisateurRepository utilisateurs;
    @Autowired private PasswordEncoder motsDePasse;

    @Test
    void ordonnanceCompleteControleeEtImprimable() throws Exception {
        String admin = login("admin-ordonnance@example.test", "test-admin-password");
        Utilisateur medecin = utilisateurs.findByEmail("admin-ordonnance@example.test").orElseThrow();
        medecin.setSpecialite("Médecine générale");
        medecin.setNumeroOrdre("CNOM-1234");
        utilisateurs.save(medecin);

        JsonNode enfant = creerPatient(admin, "fanta", Map.of("dateNaissance", LocalDate.now().minusYears(4).toString()));
        long id = enfant.get("id").asLong();
        Utilisateur praticien = new Utilisateur();
        praticien.setNom("Médecin de test");
        praticien.setEmail("medecin-ordonnance@example.test");
        praticien.setPassword(motsDePasse.encode("test-medecin-ordonnance"));
        praticien.setRoleType(roles.findByNom("MEDECIN").orElseThrow());
        utilisateurs.save(praticien);
        String jetonMedecin = login("medecin-ordonnance@example.test", "test-medecin-ordonnance");
        String ouverture = json.readTree(envoyer(jetonMedecin, "/api/dossiers/" + id + "/ouvrir", Map.of("motDePasse", "test-medecin-ordonnance"), 200))
                .get("jeton").asText();
        mvc.perform(post("/api/dossiers/" + id + "/allergies").header(HttpHeaders.AUTHORIZATION, jetonMedecin).header("X-Ouverture-Dossier", ouverture)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(
                                Map.of("agent", "Pénicilline", "categorie", "MEDICAMENT", "severite", "SEVERE", "reaction", "Œdème"))))
                .andExpect(status().isCreated());

        mvc.perform(get("/api/medecin/prescriptions/contexte/" + id).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.age").value("4 ans"))
                .andExpect(jsonPath("$.poids").doesNotExist())
                .andExpect(jsonPath("$.allergiesMedicamenteuses[0]").value("Pénicilline"));

        // Amoxicilline est une pénicilline ; le doublon et le poids manquant de l’enfant sont signalés.
        String alertes = envoyer(admin, "/api/medecin/prescriptions/controle", Map.of("patientId", id,
                "medicaments", List.of("Amoxicilline 250 mg/5 ml", "Paracétamol 120 mg/5 ml", "paracetamol 120 mg/5 ml")), 200);
        JsonNode liste = json.readTree(alertes);
        Assertions.assertTrue(alertes.contains("Allergie connue"), alertes);
        Assertions.assertTrue(alertes.contains("deux fois"), alertes);
        Assertions.assertTrue(alertes.contains("poids"), alertes);
        Assertions.assertEquals(3, liste.size(), alertes);
        String sansAlerte = envoyer(admin, "/api/medecin/prescriptions/controle", Map.of("patientId", id, "poids", 16,
                "medicaments", List.of("Paracétamol 120 mg/5 ml")), 200);
        Assertions.assertEquals("[]", sansAlerte);

        mvc.perform(get("/api/medecin/prescriptions/medicaments").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.nom == 'Paracétamol 500 mg')].forme").value(hasItem("Comprimé")));

        envoyer(admin, "/api/medecin/prescriptions/complete", Map.of("patientId", id, "lignes", List.of()), 400);
        envoyer(admin, "/api/medecin/prescriptions/complete", Map.of("patientId", id,
                "lignes", List.of(Map.of("nomMedicament", "Paracétamol 120 mg/5 ml"))), 400);
        String creee = envoyer(admin, "/api/medecin/prescriptions/complete", Map.of("patientId", id, "poids", 16.5,
                "commentaire", "Boire beaucoup d’eau.",
                "lignes", List.of(Map.of("nomMedicament", " Paracétamol 120 mg/5 ml ", "forme", "Sirop", "voie", "Orale",
                        "dosage", "7,5 ml", "frequence", "3 fois par jour", "duree", "3 jours", "quantite", "1 flacon",
                        "nonSubstituable", true, "renouvellements", 0))), 200);
        JsonNode ordonnance = json.readTree(creee);
        Assertions.assertEquals(16.5, ordonnance.get("poidsPatient").asDouble());
        int ordonnanceId = ordonnance.get("id").asInt();
        mvc.perform(get("/api/medecin/prescriptionDetail/prescription/" + ordonnanceId).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].nomMedicament").value("Paracétamol 120 mg/5 ml"))
                .andExpect(jsonPath("$[0].forme").value("Sirop"))
                .andExpect(jsonPath("$[0].nonSubstituable").value(true));

        byte[] pdf = mvc.perform(get("/api/medecin/prescriptions/" + ordonnanceId + "/pdf").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "application/pdf"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("ordonnance-" + ordonnanceId + ".pdf")))
                .andReturn().getResponse().getContentAsByteArray();
        Assertions.assertEquals("%PDF", new String(pdf, 0, 4));

        // Corriger le commentaire n'efface ni le prescripteur, ni le patient, ni la date.
        mvc.perform(put("/api/medecin/prescriptions/modifier/" + ordonnanceId).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("commentaire", "Boire et se reposer."))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.commentaire").value("Boire et se reposer."))
                .andExpect(jsonPath("$.medecin.id").value(ordonnance.get("medecin").get("id").asInt()))
                .andExpect(jsonPath("$.patient.id").value(id))
                .andExpect(jsonPath("$.datePrescription").isNotEmpty());

        // Saisie abrégée écrite en toutes lettres, quantité à acheter calculée.
        String abregee = envoyer(admin, "/api/medecin/prescriptions/complete", Map.of("patientId", id, "poids", 16.5,
                "lignes", List.of(Map.of("nomMedicament", "Amoxicilline 500 mg", "forme", "Gélule",
                        "dosage", "1 gel", "frequence", "3", "duree", "pendant 7", "instructions", "apres repas"))), 200);
        mvc.perform(get("/api/medecin/prescriptionDetail/prescription/" + json.readTree(abregee).get("id").asInt())
                        .header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(jsonPath("$[0].dosage").value("1 gélule"))
                .andExpect(jsonPath("$[0].frequence").value("3 fois par jour"))
                .andExpect(jsonPath("$[0].duree").value("7 jours"))
                .andExpect(jsonPath("$[0].instructions").value("Après le repas"))
                .andExpect(jsonPath("$[0].quantite").value("21 gélules, soit 3 plaquettes de 10"));

        // Cachet personnel du médecin, distinct de celui de la clinique.
        mvc.perform(get("/api/medecin/prescriptions/mon-cachet").header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isNotFound());
        byte[] png = java.util.Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==");
        mvc.perform(multipart("/api/medecin/prescriptions/mon-cachet")
                        .file(new org.springframework.mock.web.MockMultipartFile("fichier", "cachet.txt", "image/png", "pas une image".getBytes()))
                        .header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isBadRequest());
        mvc.perform(multipart("/api/medecin/prescriptions/mon-cachet")
                        .file(new org.springframework.mock.web.MockMultipartFile("fichier", "cachet.png", "image/png", png))
                        .header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/medecin/prescriptions/mon-cachet").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(header().string(HttpHeaders.CONTENT_TYPE, "image/png"));
        mvc.perform(get("/api/medecin/prescriptions/" + ordonnanceId + "/pdf").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk());

        // Une ordonnance vide ne s’imprime pas.
        String vide = mvc.perform(post("/api/medecin/prescriptions/ajouter").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("patient", Map.of("id", id)))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        mvc.perform(get("/api/medecin/prescriptions/" + json.readTree(vide).get("id").asInt() + "/pdf")
                        .header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.detail", containsString("aucun médicament")));

        // La pharmacie voit l’ordonnance dans sa file, avec les mentions du prescripteur ; l’ordonnance vide n’y figure pas.
        mvc.perform(get("/api/pharmacie/ordonnances/a-servir").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(ordonnanceId)))
                .andExpect(jsonPath("$[*].id", not(hasItem(json.readTree(vide).get("id").asInt()))));
        mvc.perform(get("/api/pharmacie/ordonnances/" + ordonnanceId).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lignes[0].nonSubstituable").value(true))
                .andExpect(jsonPath("$.lignes[0].quantitePrescrite").value("1 flacon"));

        // L’accueil n’a pas le droit de prescrire.
        Utilisateur accueil = new Utilisateur();
        accueil.setNom("Accueil");
        accueil.setEmail("accueil-ordonnance@example.test");
        accueil.setPassword(motsDePasse.encode("test-accueil-ordonnance"));
        accueil.setRoleType(roles.findByNom("RECEPTIONNISTE").orElseThrow());
        utilisateurs.save(accueil);
        String receptionniste = login("accueil-ordonnance@example.test", "test-accueil-ordonnance");
        mvc.perform(get("/api/medecin/prescriptions/" + ordonnanceId + "/pdf").header(HttpHeaders.AUTHORIZATION, receptionniste))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/medecin/prescriptions/complete").header(HttpHeaders.AUTHORIZATION, receptionniste)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void posologieAbregeeEcriteEnToutesLettres() {
        Assertions.assertEquals("1 comprimé", Gestion.Clinique.Samake.Service.Posologie.dose("1 comp", null));
        Assertions.assertEquals("2 comprimés", Gestion.Clinique.Samake.Service.Posologie.dose("2", "Comprimé"));
        Assertions.assertEquals("5 ml", Gestion.Clinique.Samake.Service.Posologie.dose("5", "Sirop"));
        Assertions.assertEquals("½ comprimé", Gestion.Clinique.Samake.Service.Posologie.dose("½ cp", null));
        Assertions.assertEquals("3 fois par jour", Gestion.Clinique.Samake.Service.Posologie.frequence("3"));
        Assertions.assertEquals("2 fois par jour", Gestion.Clinique.Samake.Service.Posologie.frequence("2x/j"));
        Assertions.assertEquals("Toutes les 8 heures", Gestion.Clinique.Samake.Service.Posologie.frequence("8h"));
        Assertions.assertEquals("Matin et soir", Gestion.Clinique.Samake.Service.Posologie.frequence("m et s"));
        Assertions.assertEquals("3 jours", Gestion.Clinique.Samake.Service.Posologie.duree("pendant 3"));
        Assertions.assertEquals("2 semaines", Gestion.Clinique.Samake.Service.Posologie.duree("2 sem"));
        Assertions.assertEquals("1 mois", Gestion.Clinique.Samake.Service.Posologie.duree("1 m"));
        Assertions.assertEquals("Après le repas", Gestion.Clinique.Samake.Service.Posologie.consigne("Apres le repas"));
        Assertions.assertEquals("Avant le repas", Gestion.Clinique.Samake.Service.Posologie.consigne("av repas"));
        Assertions.assertEquals("21 gélules, soit 2 boîtes de 12",
                Gestion.Clinique.Samake.Service.Posologie.quantite("1 gélule", "3 fois par jour", "7 jours", "Boîte de 12"));
        Assertions.assertEquals("113 ml, soit 2 flacons de 100 ml",
                Gestion.Clinique.Samake.Service.Posologie.quantite("7,5 ml", "3 fois par jour", "5 jours", "Flacon de 100 ml"));
        Assertions.assertEquals("2 comprimés, soit 1 plaquette de 10",
                Gestion.Clinique.Samake.Service.Posologie.quantite("2 comprimés", "Dose unique", "", null));
        // Sans conditionnement connu : plaquettes de 10, flacons de 100 ml, tubes, flacons de gouttes.
        Assertions.assertEquals("30 comprimés, soit 3 plaquettes de 10",
                Gestion.Clinique.Samake.Service.Posologie.quantite("1 comprimé", "3 fois par jour", "10 jours", null, "Comprimé"));
        Assertions.assertEquals("150 ml, soit 2 flacons de 100 ml",
                Gestion.Clinique.Samake.Service.Posologie.quantite("2 cuillères-mesure", "3 fois par jour", "5 jours", null, "Sirop"));
        Assertions.assertEquals("1 tube",
                Gestion.Clinique.Samake.Service.Posologie.quantite("1 application", "2 fois par jour", "7 jours", null, "Crème"));
        Assertions.assertEquals("1 flacon",
                Gestion.Clinique.Samake.Service.Posologie.quantite("1 goutte", "4 fois par jour", "7 jours", null, "Collyre"));
        Assertions.assertEquals("1 plaquette de 10",
                Gestion.Clinique.Samake.Service.Posologie.quantite("1 comprimé", "Si douleur ou fièvre", "", null, "Comprimé"));
        Assertions.assertEquals("6 ampoules",
                Gestion.Clinique.Samake.Service.Posologie.quantite("1 ampoule", "2 fois par jour", "3 jours", null, "Injectable"));
    }

    private JsonNode creerPatient(String jeton, String identifiant, Map<String, String> identite) throws Exception {
        MockMultipartHttpServletRequestBuilder requete = multipart("/api/medecin/patients/ajouter");
        requete.param("nom", "Coulibaly").param("prenom", identifiant)
                .param("username", identifiant + "-ordonnance").param("motDePasse", "motdepasse-test")
                .param("phone", "76001133").param("email", identifiant + "-ordonnance@example.test")
                .param("sexe", "Femme").param("adresse", "Bamako").param("poids", "").param("ethenie", "")
                .header(HttpHeaders.AUTHORIZATION, jeton);
        identite.forEach(requete::param);
        return json.readTree(mvc.perform(requete).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }

    private String envoyer(String jeton, String chemin, Map<String, ?> corps, int attendu) throws Exception {
        return mvc.perform(post(chemin).header(HttpHeaders.AUTHORIZATION, jeton)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(corps)))
                .andExpect(status().is(attendu)).andReturn().getResponse().getContentAsString();
    }

    private String login(String email, String password) throws Exception {
        String response = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(response).get("token").asText();
    }
}
