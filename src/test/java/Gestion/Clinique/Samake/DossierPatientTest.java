package Gestion.Clinique.Samake;

import Gestion.Clinique.Samake.Model.MotifConsultation;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.MotifConsultationRepository;
import Gestion.Clinique.Samake.Repository.RoleRepository;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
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
    /** Jeton d'ouverture du dossier (mot de passe retapé), envoyé avec chaque requête du test. */
    private String ouverture = "";

    @Test
    void dossierCompletDuPatient() throws Exception {
        String admin = login("admin-dossier@example.test", "test-admin-password");
        String praticien = medecin("dossier-complet", "Mariam");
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
        mvc.perform(get(dossier).header(HttpHeaders.AUTHORIZATION, praticien)).andExpect(status().isPreconditionRequired());
        ouverture = ouvrir(praticien, id, "mdp-dossier-complet");
        mvc.perform(get(dossier).header(HttpHeaders.AUTHORIZATION, praticien).header("X-Ouverture-Dossier", ouverture))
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

        String allergie = envoyer(praticien, dossier + "/allergies",
                Map.of("agent", "Amoxicilline", "categorie", "MEDICAMENT", "severite", "SEVERE", "reaction", "Urticaire géante"), 201);
        long allergieId = json.readTree(allergie).get("id").asLong();
        envoyer(praticien, dossier + "/allergies/" + allergieId + "/retirer", Map.of("motif", ""), 400);
        envoyer(praticien, dossier + "/allergies/" + allergieId + "/retirer", Map.of("motif", "Test de provocation négatif"), 200);
        envoyer(praticien, dossier + "/allergies/" + allergieId + "/retirer", Map.of("motif", "Encore"), 409);

        String antecedent = envoyer(praticien, dossier + "/antecedents",
                Map.of("categorie", "FAMILIAL", "codeCim10", "i10", "depuis", "Mère"), 201);
        org.junit.jupiter.api.Assertions.assertEquals("Hypertension essentielle (primitive)",
                json.readTree(antecedent).get("libelle").asText());
        envoyer(praticien, dossier + "/antecedents", Map.of("categorie", "MEDICAL", "codeCim10", "ZZZ"), 400);

        String diagnostic = envoyer(praticien, dossier + "/diagnostics",
                Map.of("code", "b50.9", "certitude", "SUSPECTE", "rang", "PRINCIPAL"), 201);
        long diagnosticId = json.readTree(diagnostic).get("id").asLong();
        envoyer(praticien, dossier + "/diagnostics/" + diagnosticId + "/confirmer", Map.of(), 200);
        envoyer(praticien, dossier + "/diagnostics/" + diagnosticId + "/confirmer", Map.of(), 409);
        envoyer(praticien, dossier + "/diagnostics", Map.of("code", "X00.0"), 400);
        envoyer(praticien, dossier + "/diagnostics", Map.of("code", "J18.9", "date", LocalDate.now().plusDays(1).toString()), 400);
        String second = envoyer(praticien, dossier + "/diagnostics", Map.of("code", "D50.9", "rang", "SECONDAIRE"), 201);
        envoyer(praticien, dossier + "/diagnostics/" + json.readTree(second).get("id").asLong() + "/annuler",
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

        mvc.perform(get(dossier).header(HttpHeaders.AUTHORIZATION, praticien).header("X-Ouverture-Dossier", ouverture))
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

    @Test
    void dossierProtegeParMotDePasseEtReserveAuxMedecinsAssocies() throws Exception {
        String admin = login("admin-dossier@example.test", "test-admin-password");
        String drA = medecin("dra", "Awa"), drB = medecin("drb", "Bakary");
        long idB = utilisateurs.findByEmail("drb-dossier@example.test").orElseThrow().getId();
        long id = creer(admin, "protege", Map.of("age", "30")).get("id").asLong();
        String dossier = "/api/dossiers/" + id;

        // Mauvais mot de passe, puis le Dr A ouvre le premier : il devient propriétaire.
        mvc.perform(post(dossier + "/ouvrir").header(HttpHeaders.AUTHORIZATION, drA).contentType(MediaType.APPLICATION_JSON)
                .content("{\"motDePasse\":\"faux\"}")).andExpect(status().isUnauthorized());
        String jetonA = ouvrir(drA, id, "mdp-dra");
        mvc.perform(get(dossier).header(HttpHeaders.AUTHORIZATION, drA).header("X-Ouverture-Dossier", jetonA)).andExpect(status().isOk());
        mvc.perform(get(dossier + "/acces").header(HttpHeaders.AUTHORIZATION, drA).header("X-Ouverture-Dossier", jetonA))
                .andExpect(jsonPath("$.proprietaire").value(true)).andExpect(jsonPath("$.membres.length()").value(1));

        // Le Dr B est refusé, même avec son bon mot de passe ; le jeton du Dr A ne lui sert à rien.
        mvc.perform(post(dossier + "/ouvrir").header(HttpHeaders.AUTHORIZATION, drB).contentType(MediaType.APPLICATION_JSON)
                .content("{\"motDePasse\":\"mdp-drb\"}")).andExpect(status().isForbidden());
        mvc.perform(get(dossier).header(HttpHeaders.AUTHORIZATION, drB).header("X-Ouverture-Dossier", jetonA))
                .andExpect(status().isPreconditionRequired());
        // L'administration non plus ne lit pas le dossier.
        mvc.perform(post(dossier + "/ouvrir").header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"motDePasse\":\"test-admin-password\"}")).andExpect(status().isForbidden());

        // Le Dr A associe le Dr B : il peut ouvrir. Retiré, il perd l'accès tout de suite.
        mvc.perform(post(dossier + "/acces").header(HttpHeaders.AUTHORIZATION, drA).contentType(MediaType.APPLICATION_JSON)
                .content("{\"medecinId\":" + idB + "}")).andExpect(status().isPreconditionRequired());
        mvc.perform(post(dossier + "/acces").header(HttpHeaders.AUTHORIZATION, drA).header("X-Ouverture-Dossier", jetonA).contentType(MediaType.APPLICATION_JSON)
                .content("{\"medecinId\":" + idB + "}")).andExpect(status().isOk()).andExpect(jsonPath("$.membres.length()").value(2));
        String jetonB = ouvrir(drB, id, "mdp-drb");
        mvc.perform(get(dossier).header(HttpHeaders.AUTHORIZATION, drB).header("X-Ouverture-Dossier", jetonB)).andExpect(status().isOk());
        mvc.perform(post(dossier + "/acces").header(HttpHeaders.AUTHORIZATION, drB).header("X-Ouverture-Dossier", jetonB).contentType(MediaType.APPLICATION_JSON)
                .content("{\"medecinId\":" + idB + "}")).andExpect(status().isForbidden());
        mvc.perform(delete(dossier + "/acces/" + idB).header(HttpHeaders.AUTHORIZATION, drA)
                .header("X-Ouverture-Dossier", jetonA)).andExpect(status().isOk());
        mvc.perform(get(dossier).header(HttpHeaders.AUTHORIZATION, drB).header("X-Ouverture-Dossier", jetonB)).andExpect(status().isForbidden());

        mvc.perform(put(dossier + "/proprietaire").header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("medecinId", idB, "motDePasse", "test-admin-password"))))
                .andExpect(status().isForbidden());
        mvc.perform(put(dossier + "/proprietaire").header(HttpHeaders.AUTHORIZATION, drA).header("X-Ouverture-Dossier", jetonA)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("medecinId", idB))))
                .andExpect(status().isOk());
        mvc.perform(get(dossier + "/acces").header(HttpHeaders.AUTHORIZATION, drB)
                .header("X-Ouverture-Dossier", ouvrir(drB, id, "mdp-drb")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.proprietaire").value(true));
    }

    @Test
    void consultationsEtOrdonnancesSuiventLaProtectionDuDossier() throws Exception {
        String admin = login("admin-dossier@example.test", "test-admin-password");
        String drC = medecin("drc", "Cheick"), drD = medecin("drd", "Djeneba");
        long idD = utilisateurs.findByEmail("drd-dossier@example.test").orElseThrow().getId();
        long id = creer(admin, "secret", Map.of("age", "41")).get("id").asLong();
        long c = json.readTree(mvc.perform(post("/api/medecin/Consultation/ajouter").header(HttpHeaders.AUTHORIZATION, drC)
                .contentType(MediaType.APPLICATION_JSON).content("{\"patient\":{\"id\":" + id + "},\"description\":\"atcd\",\"note\":\"note-secrete-xyz\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.medecin.nom").value("Medecin"))
                .andExpect(jsonPath("$.medecin.email").doesNotExist()).andReturn().getResponse().getContentAsString()).get("id").asLong();
        int o = json.readTree(envoyer(drC, "/api/medecin/prescriptions/ajouter", Map.of("patient", Map.of("id", id), "commentaire", "ordo-secrete-xyz"), 200)).get("id").asInt();

        // Dossier pas encore ouvert : les confrères voient la visite. Une fois protégé, seuls l'auteur et les associés.
        voit(drD, "note-secrete-xyz", 1, "ordo-secrete-xyz", 1);
        String jeton = ouvrir(drC, id, "mdp-drc");
        voit(drD, "note-secrete-xyz", 0, "ordo-secrete-xyz", 0);
        voit(drC, "note-secrete-xyz", 1, "ordo-secrete-xyz", 1);
        for (String chemin : new String[] {"Consultation/afficher/" + c, "prescriptions/afficher/" + o,
                "prescriptions/" + o + "/pdf", "prescriptionDetail/prescription/" + o})
            mvc.perform(get("/api/medecin/" + chemin).header(HttpHeaders.AUTHORIZATION, drD)).andExpect(status().isForbidden());
        for (String tous : new String[] {"Consultation/affichertous", "prescriptions/afficherTous"})
            org.junit.jupiter.api.Assertions.assertFalse(mvc.perform(get("/api/medecin/" + tous).header(HttpHeaders.AUTHORIZATION, drD))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString().contains("secrete-xyz"));
        mvc.perform(put("/api/medecin/Consultation/modifier/" + c).header(HttpHeaders.AUTHORIZATION, drD)
                .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"falsifiee\"}")).andExpect(status().isForbidden());

        mvc.perform(post("/api/dossiers/" + id + "/acces").header(HttpHeaders.AUTHORIZATION, drC).header("X-Ouverture-Dossier", jeton)
                .contentType(MediaType.APPLICATION_JSON).content("{\"medecinId\":" + idD + "}")).andExpect(status().isOk());
        voit(drD, "note-secrete-xyz", 1, "ordo-secrete-xyz", 1);

        // L'administration gère l'établissement, elle ne lit pas les visites.
        voit(admin, "note-secrete-xyz", 0, "ordo-secrete-xyz", 0);
        for (String chemin : new String[] {"Consultation/afficher/" + c, "prescriptions/afficher/" + o, "prescriptions/" + o + "/pdf"})
            mvc.perform(get("/api/medecin/" + chemin).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isForbidden());

        // Deviner le mot de passe d'un médecin sur son poste laissé ouvert : bloqué après quelques essais.
        for (int i = 0; i < 8; i++) mvc.perform(post("/api/dossiers/" + id + "/ouvrir").header(HttpHeaders.AUTHORIZATION, drD)
                .contentType(MediaType.APPLICATION_JSON).content("{\"motDePasse\":\"faux\"}")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/dossiers/" + id + "/ouvrir").header(HttpHeaders.AUTHORIZATION, drD)
                .contentType(MediaType.APPLICATION_JSON).content("{\"motDePasse\":\"faux\"}")).andExpect(status().isTooManyRequests());
    }

    private void voit(String jeton, String note, int consultations, String commentaire, int ordonnances) throws Exception {
        mvc.perform(get("/api/medecin/Consultation/page").param("q", note).header(HttpHeaders.AUTHORIZATION, jeton))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(consultations));
        mvc.perform(get("/api/medecin/prescriptions/page").param("q", commentaire).header(HttpHeaders.AUTHORIZATION, jeton))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(ordonnances));
    }

    private String medecin(String identifiant, String prenom) throws Exception {
        Utilisateur m = new Utilisateur();
        m.setNom("Medecin");
        m.setPrenom(prenom);
        m.setEmail(identifiant + "-dossier@example.test");
        m.setPassword(motsDePasse.encode("mdp-" + identifiant));
        m.setRoleType(roles.findByNom("MEDECIN").orElseThrow());
        utilisateurs.save(m);
        return login(identifiant + "-dossier@example.test", "mdp-" + identifiant);
    }

    private String ouvrir(String jeton, long patientId, String motDePasse) throws Exception {
        String r = mvc.perform(post("/api/dossiers/" + patientId + "/ouvrir").header(HttpHeaders.AUTHORIZATION, jeton)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("motDePasse", motDePasse))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(r).get("jeton").asText();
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
        return mvc.perform(post(chemin).header(HttpHeaders.AUTHORIZATION, jeton).header("X-Ouverture-Dossier", ouverture)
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
