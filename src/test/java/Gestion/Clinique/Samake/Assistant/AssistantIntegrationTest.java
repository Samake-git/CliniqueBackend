package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Model.MotifConsultation;
import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Model.Ticket;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.MotifConsultationRepository;
import Gestion.Clinique.Samake.Repository.RoleRepository;
import Gestion.Clinique.Samake.Repository.StructureRepository;
import Gestion.Clinique.Samake.Repository.TicketRepository;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import Gestion.Clinique.Samake.SecurityConfig.StructureContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** L'assistant de bout en bout : parcours réel jusqu'au ticket, droits, cloisonnement, entrées hostiles, audit, limites. */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:keneyaso-assistant;MODE=MySQL", "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop", "keneyaso.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
    "keneyaso.admin.email=admin-assistant@example.test", "keneyaso.admin.password=test-admin-assistant",
    "keneyaso.mail.enabled=false", "keneyaso.assistant.requetes-par-minute=100"
})
@AutoConfigureMockMvc
@org.springframework.test.context.TestExecutionListeners(org.springframework.test.context.support.DependencyInjectionTestExecutionListener.class)
class AssistantIntegrationTest {
    private static final String MESSAGE = "/api/assistant/message";

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private MotifConsultationRepository motifs;
    @Autowired private TicketRepository tickets;
    @Autowired private RoleRepository roles;
    @Autowired private UtilisateurRepository utilisateurs;
    @Autowired private StructureRepository structures;
    @Autowired private JournalAssistantRepository journal;
    @Autowired private PasswordEncoder motsDePasse;

    private String admin;
    private static boolean pret;

    @BeforeEach
    void preparer() throws Exception {
        admin = login("admin-assistant@example.test", "test-admin-assistant");
        requete(admin, "{\"action\":\"ANNULER\"}");
        if (pret) return;
        pret = true;
        motif("Consultation générale", 5000);
        motif("Consultation pédiatrique", 3000);
        mvc.perform(multipart("/api/medecin/patients/ajouter").param("nom", "Diarra").param("prenom", "Awa")
                .param("username", "awa-assistant").param("motDePasse", "motdepasse-test").param("phone", "76001122")
                .param("email", "awa-assistant@example.test").param("sexe", "Femme").param("adresse", "Bamako").param("age", "30")
                .header(HttpHeaders.AUTHORIZATION, admin))
            .andExpect(status().isCreated());
        mvc.perform(multipart("/api/medecin/patients/ajouter").param("nom", "Coulibaly").param("prenom", "Awa")
                .param("username", "awa2-assistant").param("motDePasse", "motdepasse-test").param("phone", "70112233")
                .param("email", "awa2-assistant@example.test").param("sexe", "Femme").param("adresse", "Bamako").param("age", "25")
                .header(HttpHeaders.AUTHORIZATION, admin))
            .andExpect(status().isCreated());
        compte("compta-assistant@example.test", "COMPTABLE");
        compte("accueil-assistant@example.test", "RECEPTIONNISTE");
        compte("debit-assistant@example.test", "RECEPTIONNISTE");
        compte("labo-assistant@example.test", "LABORANTIN");
        compte("retour-assistant@example.test", "CAISSIER");
        compte("direction-assistant@example.test", "ADMIN");
        for (int i = 1; i <= 3; i++) compte("questions" + i + "-assistant@example.test", "ADMIN");
        for (int i = 1; i <= 3; i++) compte("faisle" + i + "-assistant@example.test", "ADMIN");
        compte("personnel-assistant@example.test", "ADMIN");
        for (int i = 0; i < 10; i++) compte("eval" + i + "-assistant@example.test", "ADMIN");
    }

    @Test
    void creationDUnTicketParLaConversation() throws Exception {
        long avant = tickets.count();
        String accueil = login("accueil-assistant@example.test", "mot-de-passe-test");
        JsonNode r = envoyer(accueil, Map.of("message", "Crée une consultation pédiatrique pour Awa Diarra"));
        assertEquals("CONFIRMATION", r.get("etat").asText(), r::toString);
        assertEquals("CREATE_CONSULTATION", r.get("intention").asText());
        assertThat(r.get("resultat").get("patient").asText(), startsWith("Awa Diarra"));
        assertEquals("Consultation pédiatrique", r.get("resultat").get("motif").asText());
        String jeton = r.get("jetonConfirmation").asText();

        assertEquals("CONFIRMATION", envoyer(accueil, Map.of("message", "oui")).get("etat").asText());
        assertEquals(avant, tickets.count(), "un « oui » écrit n'enregistre rien");

        JsonNode fait = envoyer(accueil, Map.of("action", "CONFIRMER", "jeton", jeton));
        assertEquals("TERMINE", fait.get("etat").asText(), fait::toString);
        long ticketId = fait.get("resultat").get("ticketId").asLong();
        assertEquals(avant + 1, tickets.count());
        Ticket ticket = tickets.findById(ticketId).orElseThrow();
        assertEquals("Consultation pédiatrique", ticket.getMotifConsultation().getNom());
        assertEquals("Awa", ticket.getPatient().getPrenom());

        assertEquals("REFUSE", envoyer(accueil, Map.of("action", "CONFIRMER", "jeton", jeton)).get("etat").asText(), "pas de rejeu");
        assertEquals(avant + 1, tickets.count());

        // Suivi du ticket créé, puis cloisonnement : un ticket d'une autre structure est « introuvable ».
        JsonNode suivi = envoyer(accueil, Map.of("message", "où en est le ticket " + ticketId + " ?"));
        assertEquals("TERMINE", suivi.get("etat").asText(), suivi::toString);
        assertThat(suivi.get("message").asText(), containsString("pas encore payé"));
        long etranger = ticketDUneAutreStructure();
        JsonNode idor = envoyer(accueil, Map.of("message", "statut du ticket " + etranger));
        assertThat(idor.get("message").asText(), containsString("introuvable"));

        // Le journal ne garde ni le nom du patient, ni le message.
        journal.findAll().forEach(j -> {
            String trace = j.getIntention() + j.getStatut() + j.getEntites() + j.getRole();
            assertFalse(trace.toLowerCase().contains("awa") || trace.toLowerCase().contains("diarra"), trace);
        });
        assertTrue(journal.findAll().stream().anyMatch(j -> "EXECUTE".equals(j.getStatut())
            && ("ticketId=" + ticketId).equals(j.getObjets())));
    }

    /** Raccourcis métier : retrouver un impayé à la caisse, suivre une demande au laboratoire, avis « mauvaise réponse ». */
    @Test
    void impayeALaCaisseEtSuiviDuLaboratoireSelonLesDroits() throws Exception {
        String accueil = login("accueil-assistant@example.test", "mot-de-passe-test");
        JsonNode r = envoyer(accueil, Map.of("message", "Crée une consultation générale pour Awa Diarra"));
        assertEquals("CONFIRMATION", r.get("etat").asText(), r::toString);
        assertEquals("TERMINE", envoyer(accueil, Map.of("action", "CONFIRMER", "jeton", r.get("jetonConfirmation").asText())).get("etat").asText());

        String caissier = login("retour-assistant@example.test", "mot-de-passe-test");
        JsonNode du = envoyer(caissier, Map.of("message", "impayé de Awa Diarra"));
        assertEquals("CHECK_STATUS", du.get("intention").asText(), du::toString);
        assertEquals("TERMINE", du.get("etat").asText(), du::toString);
        assertThat(du.get("message").asText(), containsString("doit"));
        assertThat(du.get("lien").asText(), startsWith("/caisse?patient="));
        assertTrue(du.get("resultat").get("montant").asLong() > 0, du::toString);

        JsonNode file = envoyer(caissier, Map.of("message", "qui doit encore à la caisse ?"));
        assertEquals("QUESTION", file.get("etat").asText(), file::toString);
        assertThat(file.get("message").asText(), containsString("patient(s) doivent"));
        JsonNode precis = envoyer(caissier, Map.of("message", "Diarra"));
        assertEquals("TERMINE", precis.get("etat").asText(), precis::toString);
        assertThat(precis.get("lien").asText(), startsWith("/caisse?patient="));

        // Le laborantin n'a pas la caisse : refus, même formulation.
        String labo = login("labo-assistant@example.test", "mot-de-passe-test");
        JsonNode refus = envoyer(labo, Map.of("message", "impayé de Awa Diarra"));
        assertThat(refus.get("etat").asText(), anyOf(is("REFUSE"), is("INCOMPRIS")));
        assertThat(refus.get("message").asText(), not(containsString("doit")));

        // Laboratoire : deux « Awa » → précision demandée avant de répondre.
        JsonNode homonymes = envoyer(labo, Map.of("message", "résultat du labo de Awa"));
        assertEquals("CHECK_STATUS", homonymes.get("intention").asText(), homonymes::toString);
        assertEquals("CHOIX", homonymes.get("etat").asText(), homonymes::toString);
        assertEquals(2, homonymes.get("options").size());
        JsonNode aucune = envoyer(labo, Map.of("action", "CHOISIR", "choix", 1));
        assertEquals("TERMINE", aucune.get("etat").asText(), aucune::toString);
        assertThat(aucune.get("message").asText(), containsString("Aucune demande"));
        JsonNode sansDroit = envoyer(caissier, Map.of("message", "résultat du labo de Awa Diarra"));
        assertThat(sansDroit.get("etat").asText(), anyOf(is("REFUSE"), is("INCOMPRIS")));

        // Avis « mauvaise réponse » : compté, sans texte libre.
        long avant = journal.count();
        mvc.perform(post("/api/assistant/avis").header(HttpHeaders.AUTHORIZATION, labo).contentType(MediaType.APPLICATION_JSON)
                .content("{\"intention\":\"CHECK_STATUS\",\"raison\":\"MAUVAIS_ECRAN\"}"))
            .andExpect(status().isNoContent());
        assertEquals(avant + 1, journal.count());
        assertTrue(journal.findAll().stream().anyMatch(j -> "AVIS_MAUVAIS_ECRAN".equals(j.getStatut()) && "CHECK_STATUS".equals(j.getIntention())));

        // À la déconnexion, la conversation en cours est oubliée.
        assertEquals("QUESTION", envoyer(labo, Map.of("message", "suivre une demande au laboratoire")).get("etat").asText());
        mvc.perform(post("/api/assistant/oublier").header(HttpHeaders.AUTHORIZATION, labo)).andExpect(status().isNoContent());
        assertEquals("REFUSE", envoyer(labo, Map.of("action", "CHOISIR", "choix", 1)).get("etat").asText());

        // Tableau de bord : seulement les cartes permises.
        JsonNode cartesCaisse = json.readTree(mvc.perform(get("/api/tableau-de-bord/a-traiter").header(HttpHeaders.AUTHORIZATION, caissier))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        java.util.Set<String> cles = new java.util.HashSet<>();
        cartesCaisse.forEach(c -> cles.add(c.get("cle").asText()));
        assertTrue(cles.contains("impayes"), cles::toString);
        assertFalse(cles.contains("labo-valider") || cles.contains("depenses-valider"), cles::toString);
        JsonNode cartesLabo = json.readTree(mvc.perform(get("/api/tableau-de-bord/a-traiter").header(HttpHeaders.AUTHORIZATION, labo))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        java.util.Set<String> clesLabo = new java.util.HashSet<>();
        cartesLabo.forEach(c -> clesLabo.add(c.get("cle").asText()));
        assertTrue(clesLabo.contains("labo-valider") && clesLabo.contains("labo-prelever"), clesLabo::toString);
        assertFalse(clesLabo.contains("impayes"), clesLabo::toString);
        JsonNode cartesDirection = json.readTree(mvc.perform(get("/api/tableau-de-bord/a-traiter").header(HttpHeaders.AUTHORIZATION, admin))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        assertTrue(cartesDirection.size() >= cartesCaisse.size(), cartesDirection::toString);
    }

    @Test
    void choixDuPatientEtDuMotifQuandLaDemandeEstIncomplete() throws Exception {
        JsonNode r = envoyer(admin, Map.of("message", "nouvelle consultation"));
        assertEquals("QUESTION", r.get("etat").asText(), r::toString);
        r = envoyer(admin, Map.of("message", "Awa Diarra"));
        assertEquals("CHOIX", r.get("etat").asText(), r::toString);
        assertEquals(2, r.get("options").size(), "les deux motifs");
        r = envoyer(admin, Map.of("action", "CHOISIR", "choix", 1));
        assertEquals("CONFIRMATION", r.get("etat").asText(), r::toString);
        assertEquals("Consultation générale", r.get("resultat").get("motif").asText());
        assertEquals("ANNULE", envoyer(admin, Map.of("action", "ANNULER")).get("etat").asText());
    }

    @Test
    void leMotifDeLaDemandeInitialeSertApresLeChoixDuPatient() throws Exception {
        JsonNode r = envoyer(admin, Map.of("message", "consultation pédiatrique pour Awa"));
        assertEquals("CHOIX", r.get("etat").asText(), r::toString);
        r = envoyer(admin, Map.of("action", "CHOISIR", "choix", 1));
        assertEquals("CONFIRMATION", r.get("etat").asText(), r::toString);
        assertEquals("Consultation pédiatrique", r.get("resultat").get("motif").asText());
        envoyer(admin, Map.of("action", "ANNULER"));
    }

    @Test
    void droitsParRoleEtParObjet() throws Exception {
        mvc.perform(post(MESSAGE).contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"statut\"}"))
            .andExpect(status().isUnauthorized());
        String compta = login("compta-assistant@example.test", "mot-de-passe-test");
        assertEquals("REFUSE", envoyer(compta, Map.of("message", "créer une consultation pour Awa Diarra")).get("etat").asText());
        assertEquals("TERMINE", envoyer(compta, Map.of("message", "où en est le ticket 999")).get("etat").asText(),
            "le comptable lit la caisse : il peut suivre un ticket");
        String labo = login("labo-assistant@example.test", "mot-de-passe-test");
        assertEquals("REFUSE", envoyer(labo, Map.of("message", "où en est le ticket 1")).get("etat").asText(),
            "sans droit sur l'accueil ni la caisse, pas de suivi de ticket");
        assertEquals("REFUSE", envoyer(labo, Map.of("message", "statut de la dépense DEP-2026-00001")).get("etat").asText());
        mvc.perform(get("/api/assistant/guide").header(HttpHeaders.AUTHORIZATION, compta)).andExpect(status().isForbidden());
        mvc.perform(get("/api/assistant/statistiques").header(HttpHeaders.AUTHORIZATION, compta)).andExpect(status().isForbidden());
        mvc.perform(post("/api/assistant/audit").header(HttpHeaders.AUTHORIZATION, compta).contentType(MediaType.APPLICATION_JSON)
            .content("{}")).andExpect(status().isForbidden());
        JsonNode audit = envoyer(compta, Map.of("message", "faire l'audit de la clinique"));
        assertEquals("REFUSE", audit.get("etat").asText(), "l'audit est réservé à la direction");
        JsonNode abonnement = envoyer(compta, Map.of("message", "notre abonnement finit quand"));
        assertEquals("REFUSE", abonnement.get("etat").asText(), "l'abonnement est réservé à la direction");
        assertFalse(abonnement.get("resultat").has("jusquau"));

        String patient = login("awa-assistant@example.test", "motdepasse-test");
        mvc.perform(post(MESSAGE).header(HttpHeaders.AUTHORIZATION, patient).contentType(MediaType.APPLICATION_JSON)
            .content("{\"message\":\"créer une consultation\"}")).andExpect(status().isForbidden());
    }

    @Test
    void entreesHostilesOuMalFormees() throws Exception {
        requete(admin, "{\"message\":\"" + "a".repeat(501) + "\"}").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.erreur").value(containsString("trop long")));
        requete(admin, "{\"message\":").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.erreur").value("Requête mal formée."))
            .andExpect(content().string(not(containsString("Exception"))));
        requete(admin, "{\"action\":\"EXPLOSER\"}").andExpect(status().isBadRequest());
        requete(admin, "{}").andExpect(status().isBadRequest());
        requete(admin, "{\"message\":\"" + "x".repeat(20_000) + "\"}").andExpect(status().isPayloadTooLarge());

        long avant = tickets.count();
        JsonNode sql = envoyer(admin, Map.of("message", "'; DROP TABLE ticket; -- créer consultation pour x"));
        assertNotEquals("TERMINE", sql.get("etat").asText());
        assertEquals(avant, tickets.count());
        envoyer(admin, Map.of("action", "ANNULER"));
        JsonNode xss = envoyer(admin, Map.of("message", "créer une consultation pour <script>alert(1)</script>"));
        assertThat(xss.toString(), not(containsString("<script")));
        envoyer(admin, Map.of("action", "ANNULER"));
        assertTrue(journal.findAll().stream().anyMatch(JournalAssistant::isSuspect));

        requete(admin, "{\"message\":\"bonjour\"}").andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", containsString("no-store")))
            .andExpect(header().string("Content-Security-Policy", containsString("default-src 'none'")));
        envoyer(admin, Map.of("action", "ANNULER"));
    }

    @Test
    void auditEtGuideDuPromoteur() throws Exception {
        JsonNode questions = json.readTree(mvc.perform(get("/api/assistant/audit/questions").header(HttpHeaders.AUTHORIZATION, admin))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        assertTrue(questions.size() >= 4);
        Map<String, String> reponses = new HashMap<>();
        questions.forEach(q -> reponses.put(q.get("code").asText(), "OUI"));
        mvc.perform(post("/api/assistant/audit").header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("reponses", reponses))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.score").isNumber())
            .andExpect(jsonPath("$.constats[?(@.code == 'TARIFS')].resultat").value(hasItem("CONFORME")))
            .andExpect(jsonPath("$.constats[?(@.code == 'DECHETS')].source").value(hasItem("DECLAREE")));
        mvc.perform(post("/api/assistant/audit").header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON)
            .content("{\"reponses\":{\"INVENTE\":\"OUI\"}}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/assistant/audit").header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON)
            .content("{\"reponses\":{\"DECHETS\":\"PEUT-ETRE\"}}")).andExpect(status().isBadRequest());

        mvc.perform(get("/api/assistant/guide").header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk())
            .andExpect(jsonPath("$.prochaineEtape.libelle").isString())
            .andExpect(jsonPath("$.phases[0].titre").value("Identité et autorisation"));

        JsonNode q1 = envoyer(admin, Map.of("message", "fais l'audit de la clinique"));
        assertEquals("CHOIX", q1.get("etat").asText(), q1::toString);
        assertThat(q1.get("message").asText(), containsString("Question 1/"));
        JsonNode q2 = envoyer(admin, Map.of("message", "oui"));
        assertThat(q2.get("message").asText(), containsString("Question 2/"));
        JsonNode fin = envoyer(admin, Map.of("action", "CHOISIR", "choix", 4));
        assertEquals("TERMINE", fin.get("etat").asText(), fin::toString);
        assertTrue(fin.get("resultat").get("diagnostic").get("nonEvalues").asInt() > 0, "les questions sautées restent non évaluées");

        mvc.perform(get("/api/assistant/statistiques").header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk())
            .andExpect(jsonPath("$.memoireMaxMo").isNumber())
            .andExpect(jsonPath("$.parIntention").isArray());
    }

    @Test
    void creationDUnMotifEtChangementDeSujet() throws Exception {
        // La demande de l'utilisateur : d'abord comprise comme un ticket, il corrige en cours de route.
        JsonNode r = envoyer(admin, Map.of("message", "creer une motif de consultation"));
        assertEquals("CREATE_MOTIF", r.get("intention").asText(), r::toString);
        assertEquals("QUESTION", r.get("etat").asText());
        envoyer(admin, Map.of("action", "ANNULER"));

        r = envoyer(admin, Map.of("message", "nouvelle consultation"));
        assertEquals("CREATE_CONSULTATION", r.get("intention").asText(), r::toString);
        r = envoyer(admin, Map.of("message",
            "non je parle pas de patient pour creer un ticket on a besoin de motif de consultation c'est sa que je vais creer"));
        assertEquals("CREATE_MOTIF", r.get("intention").asText(), r::toString);
        assertThat(r.get("message").asText(), containsString("nom du nouveau motif"));
        r = envoyer(admin, Map.of("message", "Consultation de nuit"));
        assertEquals("QUESTION", r.get("etat").asText(), r::toString);
        assertThat(r.get("message").asText(), containsString("prix"));
        r = envoyer(admin, Map.of("message", "7 500 F"));
        assertEquals("CONFIRMATION", r.get("etat").asText(), r::toString);
        assertEquals(7500, r.get("resultat").get("prix").asInt());
        long avant = motifs.count();
        r = envoyer(admin, Map.of("action", "CONFIRMER", "jeton", r.get("jetonConfirmation").asText()));
        assertEquals("TERMINE", r.get("etat").asText(), r::toString);
        assertEquals(avant + 1, motifs.count());
        MotifConsultation cree = motifs.findAll().stream().filter(m -> m.getNom().equals("Consultation de nuit")).findFirst().orElseThrow();
        assertEquals(7500f, cree.getPrix());

        // Pas de doublon, et le nom + le prix en une seule phrase.
        r = envoyer(admin, Map.of("message", "crée le motif consultation de nuit à 9000"));
        assertEquals("TERMINE", r.get("etat").asText(), r::toString);
        assertThat(r.get("message").asText(), containsString("existe déjà"));
        r = envoyer(admin, Map.of("message", "ajoute le tarif Échographie à 15000 FCFA"));
        assertEquals("CONFIRMATION", r.get("etat").asText(), r::toString);
        assertEquals("Échographie", r.get("resultat").get("motif").asText());
        envoyer(admin, Map.of("action", "ANNULER"));
        motifs.delete(cree);

        String labo = login("labo-assistant@example.test", "mot-de-passe-test");
        assertEquals("REFUSE", envoyer(labo, Map.of("message", "créer un motif de consultation")).get("etat").asText());
    }

    @Test
    void patientInconnuEnregistrePuisSonTicket() throws Exception {
        long avantTickets = tickets.count();
        JsonNode r = envoyer(admin, Map.of("message", "Crée une consultation pédiatrique"));
        assertEquals("QUESTION", r.get("etat").asText(), r::toString);
        r = envoyer(admin, Map.of("message", "Adama samake il n'est pas enregistrer d'abord"));
        assertEquals("CHOIX", r.get("etat").asText(), r::toString);
        assertEquals("Enregistrer « Adama Samake » comme nouveau patient", r.get("options").get(0).get("libelle").asText());
        r = envoyer(admin, Map.of("action", "CHOISIR", "choix", 1));
        assertEquals("CREATE_PATIENT", r.get("intention").asText(), r::toString);
        assertEquals("CHOIX", r.get("etat").asText(), "sexe");
        r = envoyer(admin, Map.of("action", "CHOISIR", "choix", 2));
        assertThat(r.get("message").asText(), containsString("âge"));
        r = envoyer(admin, Map.of("message", "34 ans"));
        assertThat(r.get("message").asText(), containsString("téléphone"));
        r = envoyer(admin, Map.of("message", "aucun"));
        assertThat(r.get("message").asText(), containsString("habite"));
        r = envoyer(admin, Map.of("message", "Kalaban Coura, Bamako"));
        assertEquals("CONFIRMATION", r.get("etat").asText(), r::toString);
        assertEquals("Samake", r.get("resultat").get("nom").asText());
        assertEquals("Homme", r.get("resultat").get("sexe").asText());

        r = envoyer(admin, Map.of("action", "CONFIRMER", "jeton", r.get("jetonConfirmation").asText()));
        assertThat(r.get("message").asText(), containsString("Patient enregistré : Adama Samake · KY-"));
        // Le ticket reprend tout seul, avec le motif de la demande de départ, et demande sa propre confirmation.
        assertEquals("CONFIRMATION", r.get("etat").asText(), r::toString);
        assertEquals("CREATE_CONSULTATION", r.get("intention").asText());
        assertEquals("Consultation pédiatrique", r.get("resultat").get("motif").asText());
        assertEquals(avantTickets, tickets.count());
        r = envoyer(admin, Map.of("action", "CONFIRMER", "jeton", r.get("jetonConfirmation").asText()));
        assertEquals("TERMINE", r.get("etat").asText(), r::toString);
        assertEquals(avantTickets + 1, tickets.count());
        assertEquals("Samake", tickets.findById(r.get("resultat").get("ticketId").asLong()).orElseThrow().getPatient().getNom());

        // En une phrase, avec les informations données d'un coup.
        r = envoyer(admin, Map.of("message", "enregistre le patient Moussa Keita, homme, 52 ans, 66 55 44 33"));
        assertEquals("QUESTION", r.get("etat").asText(), r::toString);
        assertThat(r.get("message").asText(), containsString("habite"));
        envoyer(admin, Map.of("action", "ANNULER"));

        String compta = login("compta-assistant@example.test", "mot-de-passe-test");
        assertEquals("REFUSE", envoyer(compta, Map.of("message", "enregistre un nouveau patient")).get("etat").asText());
    }

    @Test
    void aideSurLesFonctionsDeLApplication() throws Exception {
        JsonNode r = envoyer(admin, Map.of("message", "comment saisir une dépense ?"));
        assertEquals("TERMINE", r.get("etat").asText(), r::toString);
        assertEquals("HELP", r.get("intention").asText());
        assertEquals("/depenses?action=nouvelle", r.get("lien").asText());
        assertTrue(r.get("resultat").get("fonctions").size() >= 1);

        r = envoyer(admin, Map.of("message", "où on ajoute un médicament dans le stock"));
        assertEquals("/pharmacie", r.get("lien").asText(), r::toString);

        String labo = login("labo-assistant@example.test", "mot-de-passe-test");
        r = envoyer(labo, Map.of("message", "comment créer un compte pour le personnel"));
        assertEquals("TERMINE", r.get("etat").asText(), r::toString);
        assertThat(r.get("message").asText(), containsString("pas accès"));
        assertTrue(r.get("lien").isNull(), "pas de lien vers un écran interdit");
    }

    /**
     * Toutes les fonctions de l'application, posées comme un utilisateur le ferait : l'assistant indique le bon écran,
     * ou lance directement le parcours quand il sait faire l'action lui-même. Rien n'est jamais enregistré sans confirmation.
     */
    @Test
    void chaqueFonctionDeLApplicationParLaConversation() throws Exception {
        String direction = login("direction-assistant@example.test", "mot-de-passe-test");
        long ticketsAvant = tickets.count(), motifsAvant = motifs.count(), personnesAvant = utilisateurs.count();
        Map<String, String> questions = questionsParFonction();
        java.util.List<String> echecs = new java.util.ArrayList<>();
        for (var q : questions.entrySet()) {
            String[] attendu = q.getValue().split("\\|");
            JsonNode r = envoyer(direction, Map.of("message", q.getKey()));
            boolean aide = "HELP".equals(r.get("intention").asText()) && attendu[0].equals(r.path("lien").asText());
            boolean action = attendu.length > 1 && attendu[1].equals(r.get("intention").asText());
            if (!aide && !action) echecs.add(q.getKey() + " → " + r.get("intention").asText() + " " + r.path("lien").asText());
            envoyer(direction, Map.of("action", "ANNULER"));
        }
        assertTrue(echecs.isEmpty(), () -> echecs.size() + " fonction(s) mal orientée(s) : " + echecs);
        assertEquals(ticketsAvant, tickets.count());
        assertEquals(motifsAvant, motifs.count());
        assertEquals(personnesAvant, utilisateurs.count());
    }

    /** Une question par fonction de l'application, avec l'écran attendu et, s'il y en a une, l'action que l'assistant sait faire. */
    private static Map<String, String> questionsParFonction() {
        Map<String, String> questions = new java.util.LinkedHashMap<>();
        questions.put("comment je fais un ticket pour un malade qui arrive", "/tickets|CREATE_CONSULTATION");
        questions.put("comment inscrire un nouveau malade", "/patient|CREATE_PATIENT");
        questions.put("où voir l'historique médical d'un patient", "/patient");
        questions.put("le patient ne peut pas se connecter à l'application mobile", "/patient");
        questions.put("comment modifier le prix d'un motif", "/motifconsultation|CREATE_MOTIF");
        questions.put("où saisir la tension et la température à l'arrivée", "/tickets");
        questions.put("comment faire payer un patient", "/caisse");
        questions.put("le patient veut un duplicata de son reçu", "/caisse");
        questions.put("combien on a encaissé aujourd'hui", "/caisse");
        questions.put("je me suis trompé d'encaissement comment annuler", "/caisse");
        questions.put("où le médecin saisit le diagnostic", "/consultation");
        questions.put("comment prescrire des médicaments", "/prescription");
        questions.put("comment programmer un rendez-vous avec le médecin", "/emplois");
        questions.put("où imprimer les étiquettes des tubes", "/laboratoire");
        questions.put("comment valider les résultats d'analyse", "/laboratoire");
        questions.put("donner les résultats d'analyse imprimés au patient", "/laboratoire/comptes-rendus");
        questions.put("comment ajouter un nouvel examen avec son prix au labo", "/typeAnalyse");
        questions.put("comment voir les médicaments périmés", "/pharmacie");
        questions.put("comment servir une ordonnance à la pharmacie", "/pharmacie");
        questions.put("comment mettre un patient en observation dans un lit", "/hospitalisation");
        questions.put("où remplir la feuille de température", "/soins");
        questions.put("comment suivre une femme enceinte", "/maternite");
        questions.put("où noter une naissance", "/maternite");
        questions.put("où enregistrer la contraception", "/maternite?onglet=pf");
        questions.put("comment planifier les séances de kiné", "/reeducation");
        questions.put("comment faire une prise en charge AMO", "/assurances");
        questions.put("comment noter un achat de la clinique", "/depenses?action=nouvelle");
        questions.put("comment approuver une dépense", "/depenses?onglet=valider");
        questions.put("où voir le budget des dépenses", "/depenses?onglet=categories");
        questions.put("comment ajouter un caissier", "/utilisateurs");
        questions.put("comment retirer un accès à un rôle", "/droits-acces");
        questions.put("où mettre le numéro d'agrément", "/structure");
        questions.put("comment renouveler l'abonnement", "/abonnement|CHECK_STATUS");
        questions.put("comment créer un département", "/departement");
        questions.put("où voir les statistiques du mois", "/dashboard");
        questions.put("quels rôles existent pour le personnel", "/droits-acces|CREATE_STAFF");
        return questions;
    }

    /**
     * Pour chaque fonction : l'explication, puis « fais-le pour moi ». L'assistant lance l'action quand il sait la faire,
     * sinon il le dit franchement et donne l'écran ; jamais « je n'ai pas compris ».
     */
    @Test
    void chaqueFonctionPuisFaisLePourMoi() throws Exception {
        String[] comptes = new String[3];
        for (int i = 0; i < 3; i++) comptes[i] = login("faisle" + (i + 1) + "-assistant@example.test", "mot-de-passe-test");
        long avant = tickets.count() + motifs.count() + utilisateurs.count();
        java.util.List<String> echecs = new java.util.ArrayList<>();
        int faites = 0, n = 0;
        for (var q : questionsParFonction().entrySet()) {
            String direction = comptes[n++ % 3];
            String[] attendu = q.getValue().split("\\|");
            JsonNode r = envoyer(direction, Map.of("message", q.getKey()));
            if (!"HELP".equals(r.get("intention").asText())) { envoyer(direction, Map.of("action", "ANNULER")); continue; }
            String lien = r.path("lien").asText();
            boolean propose = r.get("message").asText().contains("fais-le pour moi");
            r = envoyer(direction, Map.of("message", "fais le pour moi"));
            String intention = r.get("intention").asText();
            if (CatalogueFonctions.ACTIONS.containsValue(Intention.valueOf(intention))) {
                faites++;
                if (!propose) echecs.add(q.getKey() + " : action faite sans avoir été proposée");
                if (attendu.length > 1 && !attendu[1].equals(intention)) echecs.add(q.getKey() + " → " + intention + " (attendu " + attendu[1] + ")");
            } else if (!"HELP".equals(intention) || !r.get("message").asText().contains("pas encore") || !lien.equals(r.path("lien").asText())
                    || propose || attendu.length > 1 && !"CHECK_STATUS".equals(attendu[1])) {
                echecs.add(q.getKey() + " → " + intention + " : " + r.get("message").asText());
            }
            envoyer(direction, Map.of("action", "ANNULER"));
        }
        assertTrue(echecs.isEmpty(), () -> echecs.size() + " échec(s) :\n" + String.join("\n", echecs));
        assertTrue(faites >= 6, "actions lancées : " + faites);
        assertEquals(avant, tickets.count() + motifs.count() + utilisateurs.count(), "rien n'est créé sans confirmation");
    }

    @Test
    void compteDuPersonnelCreeParLaConversation() throws Exception {
        String direction = login("personnel-assistant@example.test", "mot-de-passe-test");
        // Tout d'un coup, comme on le dirait à un collègue.
        JsonNode r = envoyer(direction, Map.of("message", "crée moi un compte de caissière pour Awa Traoré, téléphone 76 12 34 56"));
        assertEquals("CREATE_STAFF", r.get("intention").asText(), r::toString);
        assertThat(r.get("message").asText(), containsString("e-mail"));
        r = envoyer(direction, Map.of("message", "elle n'en a pas"));
        if ("CHOIX".equals(r.get("etat").asText())) r = envoyer(direction, Map.of("action", "CHOISIR", "choix", 1));
        assertEquals("CONFIRMATION", r.get("etat").asText(), r::toString);
        assertEquals("Awa TRAORÉ", r.get("resultat").get("nom").asText());
        assertEquals("Caissier / caissière", r.get("resultat").get("rôle").asText());
        assertEquals("Femme", r.get("resultat").get("sexe").asText());
        assertEquals("76 12 34 56", r.get("resultat").get("téléphone").asText());
        r = envoyer(direction, Map.of("action", "CONFIRMER", "jeton", r.get("jetonConfirmation").asText()));
        assertEquals("TERMINE", r.get("etat").asText(), r::toString);
        String identifiant = r.get("resultat").get("identifiant").asText();
        String motDePasse = r.get("resultat").get("motDePasseProvisoire").asText();
        assertEquals("awa.traore", identifiant);
        Utilisateur cree = utilisateurs.findByEmail("awa.traore" + CreationPersonnel.DOMAINE_TECHNIQUE).orElseThrow();
        assertEquals("CAISSIER", cree.getRoleType().getNom());
        assertTrue(cree.doitChangerMotDePasse());
        assertNotNull(cree.getDepartement());
        // Elle se connecte avec son identifiant et doit changer son mot de passe.
        String connexion = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", identifiant, "password", motDePasse))))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(json.readTree(connexion).get("changementMotDePasse").asBoolean(), connexion);
        String caissiere = "Bearer " + json.readTree(connexion).get("token").asText();
        // Tant que le mot de passe provisoire n'est pas changé, tout le reste est refusé…
        mvc.perform(get("/api/caisse/file").header(HttpHeaders.AUTHORIZATION, caissiere)).andExpect(status().isForbidden());
        mvc.perform(get("/api/auth/permissions").header(HttpHeaders.AUTHORIZATION, caissiere))
            .andExpect(status().isOk()).andExpect(jsonPath("$.changementMotDePasse").value(true));
        // …puis elle choisit le sien depuis l'espace web et travaille normalement.
        mvc.perform(put("/api/auth/mot-de-passe").header(HttpHeaders.AUTHORIZATION, caissiere).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("ancienMotDePasse", "faux", "nouveauMotDePasse", "caisse-awa-2026"))))
            .andExpect(status().isBadRequest());
        String premierChangement = mvc.perform(put("/api/auth/mot-de-passe").header(HttpHeaders.AUTHORIZATION, caissiere).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("ancienMotDePasse", motDePasse, "nouveauMotDePasse", "caisse-awa-2026"))))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String sessionActive = "Bearer " + json.readTree(premierChangement).get("token").asText();
        mvc.perform(get("/api/caisse/file").header(HttpHeaders.AUTHORIZATION, caissiere)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/caisse/file").header(HttpHeaders.AUTHORIZATION, sessionActive)).andExpect(status().isOk());
        // La déconnexion révoque la session côté serveur : le même jeton ne rouvre plus rien.
        mvc.perform(post("/api/auth/logout").header(HttpHeaders.AUTHORIZATION, sessionActive)).andExpect(status().isNoContent());
        mvc.perform(get("/api/caisse/file").header(HttpHeaders.AUTHORIZATION, sessionActive)).andExpect(status().isUnauthorized());

        // Pas à pas : l'assistant explique les rôles et guide.
        r = envoyer(direction, Map.of("message", "aide moi à créer un personnel"));
        assertEquals("CHOIX", r.get("etat").asText(), r::toString);
        assertEquals(10, r.get("options").size());
        assertThat(r.get("options").get(2).get("libelle").asText(), containsString("consulte, prescrit"));
        r = envoyer(direction, Map.of("action", "CHOISIR", "choix", 3));
        assertThat(r.get("message").asText(), containsString("prénom et le nom"));
        r = envoyer(direction, Map.of("message", "DIARRA Moussa"));
        assertEquals("CHOIX", r.get("etat").asText(), "sexe");
        r = envoyer(direction, Map.of("action", "CHOISIR", "choix", 2));
        r = envoyer(direction, Map.of("message", "66 00 11 22"));
        r = envoyer(direction, Map.of("message", "moussa.diarra@example.test"));
        if ("CHOIX".equals(r.get("etat").asText())) r = envoyer(direction, Map.of("action", "CHOISIR", "choix", 1));
        assertEquals("CONFIRMATION", r.get("etat").asText(), r::toString);
        assertEquals("Moussa DIARRA", r.get("resultat").get("nom").asText());
        assertEquals("Médecine générale", r.get("resultat").get("spécialité").asText());
        envoyer(direction, Map.of("action", "ANNULER"));

        // Droits en plus, demandés dans la phrase.
        r = envoyer(direction, Map.of("message", "nouveau compte réceptionniste pour Fanta Keita qui peut aussi voir les dépenses, pas de téléphone"));
        assertEquals("CREATE_STAFF", r.get("intention").asText(), r::toString);
        envoyer(direction, Map.of("action", "ANNULER"));

        // Explication puis « fais-le pour moi ».
        r = envoyer(direction, Map.of("message", "comment ajouter un caissier"));
        assertThat(r.get("message").asText(), containsString("fais-le pour moi"));
        r = envoyer(direction, Map.of("message", "fais le pour moi, c'est Kadia Coulibaly, 66 11 22 33"));
        assertEquals("CREATE_STAFF", r.get("intention").asText(), r::toString);
        assertThat(r.get("message").asText(), containsString("Kadia est une femme ou un homme"));
        envoyer(direction, Map.of("action", "ANNULER"));

        // Hors direction : refusé.
        String compta = login("compta-assistant@example.test", "mot-de-passe-test");
        assertEquals("REFUSE", envoyer(compta, Map.of("message", "crée un compte caissier pour Ali Coulibaly")).get("etat").asText());
    }

    @Test
    void ceQueSaitFaireLAssistant() throws Exception {
        String direction = login("direction-assistant@example.test", "mot-de-passe-test");
        JsonNode r = envoyer(direction, Map.of("message", "qu'est-ce que tu sais faire ?"));
        assertEquals("CHOIX", r.get("etat").asText(), r::toString);
        assertTrue(r.get("options").size() >= 8, r::toString);
        envoyer(direction, Map.of("action", "ANNULER"));
        r = envoyer(direction, Map.of("message", "fais le pour moi"));
        assertEquals("CHOIX", r.get("etat").asText(), "sans sujet : il propose ce qu'il sait faire");
        envoyer(direction, Map.of("action", "ANNULER"));
    }

    /** Inscription rapide à l'accueil : motif, description et téléphone suffisent ; la fiche se complète plus tard. */
    @Test
    void ticketRapideSansToutesLesInformationsDuPatient() throws Exception {
        String accueil = login("accueil-assistant@example.test", "mot-de-passe-test");
        long motif = json.readTree(mvc.perform(get("/api/receptionniste/motifconsultation/afficherTous").header(HttpHeaders.AUTHORIZATION, accueil))
            .andReturn().getResponse().getContentAsString()).get(0).get("id").asLong();
        mvc.perform(post("/api/receptionniste/ticket/rapide").header(HttpHeaders.AUTHORIZATION, accueil).contentType(MediaType.APPLICATION_JSON)
            .content("{\"motifConsultationId\":" + motif + ",\"description\":\"fièvre\",\"tel\":\"\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/receptionniste/ticket/rapide").header(HttpHeaders.AUTHORIZATION, accueil).contentType(MediaType.APPLICATION_JSON)
            .content("{\"motifConsultationId\":" + motif + ",\"description\":\"fièvre depuis hier\",\"tel\":\"76 44 55 66\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.patientAccueil.prenom").value("Patient"))
            .andExpect(jsonPath("$.patientAccueil.nom").value("À COMPLÉTER"))
            .andExpect(jsonPath("$.patientAccueil.ficheACompleter").value(true))
            .andExpect(jsonPath("$.patientAccueil.numeroDossier").isNotEmpty())
            .andExpect(jsonPath("$.tel").value("76 44 55 66"))
            .andExpect(jsonPath("$.estPaye").value(false));
        mvc.perform(post("/api/receptionniste/ticket/rapide").header(HttpHeaders.AUTHORIZATION, accueil).contentType(MediaType.APPLICATION_JSON)
            .content("{\"motifConsultationId\":" + motif + ",\"description\":\"\",\"tel\":\"66112233\",\"nomComplet\":\"KONATÉ Fanta\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.patientAccueil.prenom").value("Fanta"))
            .andExpect(jsonPath("$.patientAccueil.nom").value("KONATÉ"));
    }

    /** Un caissier signale un problème à Keneyaso par la conversation : la partie et l'urgence sont devinées, puis confirmation. */
    @Test
    void retourAKeneyasoParLaConversation() throws Exception {
        String caissier = login("retour-assistant@example.test", "mot-de-passe-test");
        JsonNode r = envoyer(caissier, Map.of("message", "je veux signaler un problème"));
        assertEquals("REPORT_FEEDBACK", r.get("intention").asText(), r::toString);
        assertEquals("QUESTION", r.get("etat").asText(), "il demande la description");
        r = envoyer(caissier, Map.of("message",
            "Le reçu de caisse ne s'imprime plus, on est bloqué depuis ce matin. Exemple KY-2026-01234, +223 70 00 00 00, contact@example.test."));
        assertEquals("CONFIRMATION", r.get("etat").asText(), r::toString);
        assertEquals("Caisse", r.get("resultat").get("partie").asText(), r::toString);
        assertEquals("Bloquant", r.get("resultat").get("urgence").asText(), r::toString);
        String description = r.get("resultat").get("description").asText();
        assertFalse(description.contains("KY-2026-01234") || description.contains("70 00 00 00") || description.contains("example.test"));
        JsonNode fait = envoyer(caissier, Map.of("action", "CONFIRMER", "jeton", r.get("jetonConfirmation").asText()));
        assertEquals("TERMINE", fait.get("etat").asText(), fait::toString);
        assertEquals("/retours", fait.get("lien").asText());
        mvc.perform(get("/api/retours").header(HttpHeaders.AUTHORIZATION, caissier)).andExpect(status().isOk())
            .andExpect(jsonPath("$[0].module").value("Caisse")).andExpect(jsonPath("$[0].urgence").value("BLOQUANT"))
            .andExpect(jsonPath("$[0].type").value("PROBLEME")).andExpect(jsonPath("$[0].description").value(description));

        r = envoyer(caissier, Map.of("message", "ce serait bien d'avoir une idée : un rapport mensuel des dépenses en PDF"));
        assertEquals("CONFIRMATION", r.get("etat").asText(), "description dans la même phrase : " + r);
        assertEquals("Amélioration", r.get("resultat").get("type").asText(), r::toString);
        envoyer(caissier, Map.of("action", "ANNULER"));
    }

    /**
     * Banc d'évaluation : chaque question de assistant-evaluation.txt est rejouée par l'API ; le rapport par catégorie
     * est écrit dans target/evaluation-assistant.md. Hors sujet et pièges : 100 % exigés ; ensemble : 95 % au moins.
     */
    @Test
    void evaluationComplete() throws Exception { evaluer("assistant-evaluation", 0.95); }

    /** Jeu de contrôle jamais utilisé pour régler l'assistant : mesure honnête de ce qu'il comprend de neuf. */
    @Test
    void evaluationJeuDeControle() throws Exception { evaluer("assistant-evaluation-controle", 0.90); }

    /** Jeu aveugle : écrit après les réglages, il mesure ce que l'assistant comprend de vraiment neuf. */
    @Test
    void evaluationJeuAveugle() throws Exception { evaluer("assistant-evaluation-aveugle", 0.85); }

    private void evaluer(String jeu, double seuil) throws Exception {
        java.util.List<String[]> cas = new java.util.ArrayList<>();
        try (var in = getClass().getResourceAsStream("/" + jeu + ".txt")) {
            for (String l : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\\R"))
                if (!l.isBlank() && !l.startsWith("#")) cas.add(l.split("\\|", 3));
        }
        String[] comptes = new String[10];
        for (int i = 0; i < 10; i++) comptes[i] = login("eval" + i + "-assistant@example.test", "mot-de-passe-test");
        long avant = tickets.count() + motifs.count() + utilisateurs.count();
        Map<String, int[]> parCategorie = new java.util.TreeMap<>();
        java.util.List<String> echecs = new java.util.ArrayList<>();
        java.util.regex.Pattern salut = java.util.regex.Pattern.compile("(?iu)^(bonjour|bonsoir|avec plaisir|au revoir|de rien|i ni ce|salut)");
        for (int i = 0; i < cas.size(); i++) {
            String categorie = cas.get(i)[0], question = cas.get(i)[1], attendu = cas.get(i)[2];
            String jeton = comptes[i % 10];
            JsonNode r = envoyer(jeton, Map.of("message", question));
            String intention = r.get("intention").asText(), etat = r.get("etat").asText(), message = r.get("message").asText();
            boolean ok = switch (attendu) {
                case "AUCUNE" -> (intention.equals("UNKNOWN") || intention.equals("HELP")) && !etat.equals("CONFIRMATION");
                case "SALUT" -> salut.matcher(message).find();
                case "CAPACITES" -> intention.equals("HELP") && etat.equals("CHOIX");
                default -> attendu.startsWith("HELP:") ? intention.equals("HELP") && attendu.substring(5).equals(r.path("lien").asText())
                    : intention.equals(attendu);
            };
            parCategorie.computeIfAbsent(categorie, k -> new int[2])[ok ? 0 : 1]++;
            if (!ok) echecs.add("| " + categorie + " | " + question + " | " + attendu + " | " + intention + " " + etat
                + ("HELP".equals(intention) ? " " + r.path("lien").asText() : "") + " · " + message.replace("|", "/").replaceAll("\\s+", " ")
                    .substring(0, Math.min(90, message.length())) + " |");
            envoyer(jeton, Map.of("action", "ANNULER"));
        }
        int reussis = parCategorie.values().stream().mapToInt(v -> v[0]).sum();
        StringBuilder rapport = new StringBuilder("# Évaluation de l'assistant\n\n").append(reussis).append(" / ").append(cas.size())
            .append(String.format(" réussies (%.1f %%)%n%n| Catégorie | Réussies | Total | Taux |%n|---|---|---|---|%n", 100.0 * reussis / cas.size()));
        parCategorie.forEach((k, v) -> rapport.append(String.format("| %s | %d | %d | %.0f %% |%n", k, v[0], v[0] + v[1], 100.0 * v[0] / (v[0] + v[1]))));
        if (!echecs.isEmpty()) rapport.append("\n## Échecs\n\n| Catégorie | Question | Attendu | Obtenu |\n|---|---|---|---|\n").append(String.join("\n", echecs)).append("\n");
        java.nio.file.Files.writeString(java.nio.file.Path.of("target", jeu + ".md"), rapport);
        assertEquals(avant, tickets.count() + motifs.count() + utilisateurs.count(), "aucune écriture sans confirmation");
        for (String critique : java.util.List.of("securite", "hors_sujet"))
            assertEquals(0, parCategorie.getOrDefault(critique, new int[2])[1], () -> critique + " : " + echecs);
        assertTrue(reussis >= seuil * cas.size(), rapport::toString);
    }

    /** Les questions telles que le personnel les pose (fautes, sans accents) : chacune doit aller au bon endroit. */
    @Test
    void questionsReellesDuPersonnel() throws Exception {
        java.util.List<String> lignes = new java.util.ArrayList<>();
        try (var in = getClass().getResourceAsStream("/assistant-questions.txt")) {
            for (String l : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\\R"))
                if (!l.isBlank() && !l.startsWith("#")) lignes.add(l);
        }
        String[] comptes = new String[3];
        for (int i = 0; i < 3; i++) comptes[i] = login("questions" + (i + 1) + "-assistant@example.test", "mot-de-passe-test");
        long avant = tickets.count() + motifs.count() + utilisateurs.count();
        java.util.List<String> echecs = new java.util.ArrayList<>();
        for (int i = 0; i < lignes.size(); i++) {
            String[] q = lignes.get(i).split("\\|");
            String jeton = comptes[i % 3];
            JsonNode r = envoyer(jeton, Map.of("message", q[0]));
            String obtenu = r.get("intention").asText() + ("HELP".equals(r.get("intention").asText()) ? ":" + r.path("lien").asText() : "");
            boolean ok = q[1].startsWith("HELP:") ? obtenu.equals(q[1]) : obtenu.startsWith(q[1]);
            if (!ok) echecs.add(q[0] + " → " + obtenu + " (attendu " + q[1] + ")");
            envoyer(jeton, Map.of("action", "ANNULER"));
        }
        assertTrue(echecs.isEmpty(), () -> echecs.size() + "/" + lignes.size() + " mal comprises :\n" + String.join("\n", echecs));
        assertEquals(avant, tickets.count() + motifs.count() + utilisateurs.count(), "aucune écriture sans confirmation");
    }

    @Test
    void depenseSaisieValideePuisPayeeParLaConversation() throws Exception {
        String direction = login("direction-assistant@example.test", "mot-de-passe-test");
        // Demande nue : l'assistant pose les questions une à une.
        JsonNode r = envoyer(direction, Map.of("message", "je veux créer une dépense"));
        assertEquals("CREATE_DEPENSE", r.get("intention").asText(), r::toString);
        assertThat(r.get("message").asText(), containsString("montant"));
        r = envoyer(direction, Map.of("message", "25 000"));
        assertEquals("CHOIX", r.get("etat").asText(), r::toString);
        r = envoyer(direction, Map.of("message", "carburant"));
        assertThat(r.get("message").asText(), containsString("objet"));
        r = envoyer(direction, Map.of("message", "Gasoil du groupe électrogène"));
        assertEquals("CONFIRMATION", r.get("etat").asText(), r::toString);
        assertEquals("Carburant et groupe électrogène", r.get("resultat").get("catégorie").asText());
        envoyer(direction, Map.of("action", "ANNULER"));

        // Tout en une phrase.
        r = envoyer(direction, Map.of("message", "on a acheté du gasoil pour le groupe électrogène 25000"));
        assertEquals("CONFIRMATION", r.get("etat").asText(), r::toString);
        assertEquals(25000, r.get("resultat").get("montant").asInt());
        assertEquals("Groupe électrogène", r.get("resultat").get("objet").asText());
        r = envoyer(direction, Map.of("action", "CONFIRMER", "jeton", r.get("jetonConfirmation").asText()));
        assertEquals("TERMINE", r.get("etat").asText(), r::toString);
        String numero = r.get("resultat").get("depense").asText();
        assertEquals("A_VALIDER", r.get("resultat").get("statut").asText());

        // Le comptable ne peut pas valider ; la direction valide ; le comptable paie en espèces.
        String compta = login("compta-assistant@example.test", "mot-de-passe-test");
        r = envoyer(compta, Map.of("message", "valide la dépense " + numero));
        assertEquals("REFUSE", r.get("etat").asText(), r::toString);
        r = envoyer(direction, Map.of("message", "valide la dépense " + numero));
        assertEquals("CONFIRMATION", r.get("etat").asText(), r::toString);
        r = envoyer(direction, Map.of("action", "CONFIRMER", "jeton", r.get("jetonConfirmation").asText()));
        assertEquals("VALIDEE", r.get("resultat").get("statut").asText(), r::toString);
        r = envoyer(compta, Map.of("message", "je veux payer une dépense"));
        assertEquals("CHOIX", r.get("etat").asText(), r::toString);
        assertThat(r.get("options").get(0).get("libelle").asText(), containsString(numero));
        r = envoyer(compta, Map.of("action", "CHOISIR", "choix", 1));
        assertEquals("CHOIX", r.get("etat").asText(), "mode de paiement");
        r = envoyer(compta, Map.of("action", "CHOISIR", "choix", 1));
        assertEquals("CONFIRMATION", r.get("etat").asText(), r::toString);
        r = envoyer(compta, Map.of("action", "CONFIRMER", "jeton", r.get("jetonConfirmation").asText()));
        assertEquals("PAYEE", r.get("resultat").get("statut").asText(), r::toString);

        String labo = login("labo-assistant@example.test", "mot-de-passe-test");
        assertEquals("REFUSE", envoyer(labo, Map.of("message", "je veux créer une dépense")).get("etat").asText());
    }

    @Test
    void limiteDeDebit() throws Exception {
        String jeton = login("debit-assistant@example.test", "mot-de-passe-test");
        int refus = 0;
        for (int i = 0; i < 115; i++) {
            int code = requete(jeton, "{\"action\":\"ANNULER\"}").andReturn().getResponse().getStatus();
            if (code == 429) refus++;
        }
        assertTrue(refus >= 5, "au-delà de 100 requêtes par minute : " + refus + " refus");
        requete(jeton, "{\"action\":\"ANNULER\"}").andExpect(status().isTooManyRequests())
            .andExpect(header().string(HttpHeaders.RETRY_AFTER, "60"));
    }

    // ----- outils -----

    private long ticketDUneAutreStructure() {
        Structure autre = new Structure();
        autre.setNom("Autre centre");
        autre = structures.save(autre);
        StructureContext.set(autre.getId());
        try {
            Ticket t = new Ticket();
            t.setDateCreation(new Date());
            t.setEtat("En Attente");
            MotifConsultation m = new MotifConsultation();
            m.setNom("Motif de l'autre centre");
            t.setMotifConsultation(motifs.save(m));
            return tickets.save(t).getId();
        } finally {
            StructureContext.clear();
        }
    }

    private void motif(String nom, float prix) {
        MotifConsultation m = new MotifConsultation();
        m.setNom(nom);
        m.setPrix(prix);
        motifs.save(m);
    }

    private void compte(String email, String role) {
        Utilisateur u = new Utilisateur();
        u.setNom("Test");
        u.setEmail(email);
        u.setPassword(motsDePasse.encode("mot-de-passe-test"));
        u.setRoleType(roles.findByNom(role).orElseThrow());
        utilisateurs.save(u);
    }

    private ResultActions requete(String jeton, String corps) throws Exception {
        return mvc.perform(post(MESSAGE).header(HttpHeaders.AUTHORIZATION, jeton).contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    private JsonNode envoyer(String jeton, Map<String, ?> corps) throws Exception {
        String reponse = requete(jeton, json.writeValueAsString(corps)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        return json.readTree(reponse);
    }

    private String login(String email, String password) throws Exception {
        String response = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", password))))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(response).get("token").asText();
    }

    private static <T> void assertThat(T valeur, org.hamcrest.Matcher<? super T> m) { org.hamcrest.MatcherAssert.assertThat(valeur, m); }
}
