package Gestion.Clinique.Samake;

import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.RoleRepository;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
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
        envoyer(admin, "/api/dossiers/" + id + "/allergies",
                Map.of("agent", "Pénicilline", "categorie", "MEDICAMENT", "severite", "SEVERE", "reaction", "Œdème"), 201);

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
