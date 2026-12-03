package Gestion.Clinique.Samake;

import Gestion.Clinique.Samake.Model.MotifConsultation;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.MotifConsultationRepository;
import Gestion.Clinique.Samake.Repository.RoleRepository;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Dossier patient structuré : identité, n° de dossier, allergies, antécédents, CIM-10, constantes, droits. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:keneyaso-dossier;MODE=MySQL",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "keneyaso.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "keneyaso.admin.email=admin-dossier@example.test",
        "keneyaso.admin.password=test-admin-password",
        "keneyaso.mail.enabled=false"
})
@AutoConfigureMockMvc
@org.springframework.test.context.TestExecutionListeners(org.springframework.test.context.support.DependencyInjectionTestExecutionListener.class)
class DossierPatientTest {
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private RoleRepository roles;
    @Autowired private UtilisateurRepository utilisateurs;
    @Autowired private MotifConsultationRepository motifs;
    @Autowired private PasswordEncoder motsDePasse;

    @Test
    void dossierCompletDuPatient() throws Exception {
        String admin = login("admin-dossier@example.test", "test-admin-password");
        int annee = LocalDate.now().getYear();
        LocalDate naissance = LocalDate.now().minusMonths(8).minusDays(3);

        JsonNode bebe = creer(admin, "awa", Map.of("dateNaissance", naissance.toString(), "groupeSanguin", "o+",
                "contactUrgenceNom", "Mariam Diarra", "contactUrgenceTelephone", "76001122", "contactUrgenceLien", "Mère"));
        String numero = bebe.get("numeroDossier").asText();
        org.junit.jupiter.api.Assertions.assertTrue(numero.matches("KY-" + annee + "-\\d{5}"), numero);
        JsonNode adulte = creer(admin, "moussa", Map.of("age", "40"));
        org.junit.jupiter.api.Assertions.assertTrue(adulte.get("dateNaissanceEstimee").asBoolean());
        int suivant = Integer.parseInt(adulte.get("numeroDossier").asText().substring(8));
        org.junit.jupiter.api.Assertions.assertEquals(Integer.parseInt(numero.substring(8)) + 1, suivant);

        patient(admin, "futur", Map.of("dateNaissance", LocalDate.now().plusDays(2).toString()))
                .andExpect(status().isBadRequest());
        patient(admin, "sansage", Map.of()).andExpect(status().isBadRequest());
        patient(admin, "groupe", Map.of("age", "20", "groupeSanguin", "Z+")).andExpect(status().isBadRequest());

        long id = bebe.get("id").asLong();
        String dossier = "/api/dossiers/" + id;
        mvc.perform(get(dossier).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.identite.numeroDossier").value(numero))
                .andExpect(jsonPath("$.identite.ageLibelle").value("8 mois"))
                .andExpect(jsonPath("$.identite.groupeSanguin").value("O+"))
                .andExpect(jsonPath("$.identite.contactUrgenceLien").value("Mère"))
                .andExpect(jsonPath("$.allergies").isEmpty());

        mvc.perform(get("/api/medecin/patients/page").param("q", numero.toLowerCase()).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.contenu[0].id").value((int) id));

        mvc.perform(get("/api/cim10").param("q", "palud").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[*].code", hasItem("B54")));
        mvc.perform(get("/api/cim10").param("q", "diabete").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[*].code", hasItem("E11.9")));
        mvc.perform(get("/api/cim10").param("q", "b50").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].code", startsWith("B50")))
                .andExpect(jsonPath("$[0].chapitre").value("Maladies infectieuses et parasitaires"));

        String allergie = envoyer(admin, dossier + "/allergies",
                Map.of("agent", "Amoxicilline", "categorie", "MEDICAMENT", "severite", "SEVERE", "reaction", "Urticaire géante"), 201);
        long allergieId = json.readTree(allergie).get("id").asLong();
        envoyer(admin, dossier + "/allergies/" + allergieId + "/retirer", Map.of("motif", ""), 400);
        envoyer(admin, dossier + "/allergies/" + allergieId + "/retirer", Map.of("motif", "Test de provocation négatif"), 200);
        envoyer(admin, dossier + "/allergies/" + allergieId + "/retirer", Map.of("motif", "Encore"), 409);

        String antecedent = envoyer(admin, dossier + "/antecedents",
                Map.of("categorie", "FAMILIAL", "codeCim10", "i10", "depuis", "Mère"), 201);
        org.junit.jupiter.api.Assertions.assertEquals("Hypertension essentielle (primitive)",
                json.readTree(antecedent).get("libelle").asText());
        envoyer(admin, dossier + "/antecedents", Map.of("categorie", "MEDICAL", "codeCim10", "ZZZ"), 400);

        String diagnostic = envoyer(admin, dossier + "/diagnostics",
                Map.of("code", "b50.9", "certitude", "SUSPECTE", "rang", "PRINCIPAL"), 201);
        long diagnosticId = json.readTree(diagnostic).get("id").asLong();
        envoyer(admin, dossier + "/diagnostics/" + diagnosticId + "/confirmer", Map.of(), 200);
        envoyer(admin, dossier + "/diagnostics/" + diagnosticId + "/confirmer", Map.of(), 409);
        envoyer(admin, dossier + "/diagnostics", Map.of("code", "X00.0"), 400);
        envoyer(admin, dossier + "/diagnostics", Map.of("code", "J18.9", "date", LocalDate.now().plusDays(1).toString()), 400);
        String second = envoyer(admin, dossier + "/diagnostics", Map.of("code", "D50.9", "rang", "SECONDAIRE"), 201);
        envoyer(admin, dossier + "/diagnostics/" + json.readTree(second).get("id").asLong() + "/annuler",
                Map.of("motif", "Erreur de saisie"), 200);

        MotifConsultation motif = new MotifConsultation();
        motif.setNom("Consultation pédiatrique");
        motif.setPrix(2000);
        motif = motifs.save(motif);
        String ticket = mvc.perform(post("/api/receptionniste/ticket/Creer").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("description", "Fièvre",
                                "tel", "76001122", "motifConsultation", Map.of("id", motif.getId()), "patientId", id))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String triage = "/api/triage/tickets/" + json.readTree(ticket).get("id").asLong();
        envoyer(admin, triage, Map.of("priorite", "PRIORITAIRE", "temperature", 39.2, "poids", 8.4, "taille", 70,
                "frequenceRespiratoire", 42, "glycemie", 0.9), 201);
        envoyer(admin, triage, Map.of("priorite", "ROUTINE", "taille", 5), 409);

        mvc.perform(get(dossier).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allergies[0].active").value(false))
                .andExpect(jsonPath("$.allergies[0].motifRetrait").value("Test de provocation négatif"))
                .andExpect(jsonPath("$.antecedents[0].codeCim10").value("I10"))
                .andExpect(jsonPath("$.diagnostics[?(@.code == 'B50.9')].certitude", contains("CONFIRME")))
                .andExpect(jsonPath("$.diagnostics[?(@.code == 'D50.9')].annule", contains(true)))
                .andExpect(jsonPath("$.constantes[0].temperature").value(39.2))
                .andExpect(jsonPath("$.constantes[0].imc").value(17.1))
                .andExpect(jsonPath("$.constantes[0].frequenceRespiratoire").value(42));

        Utilisateur accueil = new Utilisateur();
        accueil.setNom("Accueil");
        accueil.setEmail("accueil-dossier@example.test");
        accueil.setPassword(motsDePasse.encode("test-accueil-dossier"));
        accueil.setRoleType(roles.findByNom("RECEPTIONNISTE").orElseThrow());
        utilisateurs.save(accueil);
        String receptionniste = login("accueil-dossier@example.test", "test-accueil-dossier");
        mvc.perform(get(dossier).header(HttpHeaders.AUTHORIZATION, receptionniste)).andExpect(status().isForbidden());
        mvc.perform(post(dossier + "/allergies").header(HttpHeaders.AUTHORIZATION, receptionniste)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
    }

    private JsonNode creer(String jeton, String identifiant, Map<String, String> identite) throws Exception {
        String reponse = patient(jeton, identifiant, identite).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(reponse);
    }

    private org.springframework.test.web.servlet.ResultActions patient(String jeton, String identifiant,
                                                                       Map<String, String> identite) throws Exception {
        MockMultipartHttpServletRequestBuilder requete = multipart("/api/medecin/patients/ajouter");
        requete.param("nom", "Diarra").param("prenom", identifiant)
                .param("username", identifiant + "-dossier").param("motDePasse", "motdepasse-test")
                .param("phone", "76001122").param("email", identifiant + "-dossier@example.test")
                .param("sexe", "Femme").param("adresse", "Bamako").param("poids", "").param("ethenie", "")
                .header(HttpHeaders.AUTHORIZATION, jeton);
        identite.forEach(requete::param);
        return mvc.perform(requete);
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
