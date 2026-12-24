package Gestion.Clinique.Samake;

import Gestion.Clinique.Samake.Model.MotifConsultation;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Coupure dans une clinique à plusieurs postes : accueil, caisse et médecin notent chacun le même patient sans se voir. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:keneyaso-ameliorations;MODE=MySQL", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop", "keneyaso.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "keneyaso.admin.email=admin-amelioration@example.test", "keneyaso.admin.password=test-admin-password", "keneyaso.mail.enabled=false"})
@AutoConfigureMockMvc
@org.springframework.test.context.TestExecutionListeners(org.springframework.test.context.support.DependencyInjectionTestExecutionListener.class)
class VisiteSepareeTest {
    private static final Instant COUPURE = Instant.now().minus(Duration.ofHours(30)).truncatedTo(ChronoUnit.SECONDS);
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private RoleRepository roles;
    @Autowired private UtilisateurRepository utilisateurs;
    @Autowired private MotifConsultationRepository motifs;
    @Autowired private PasswordEncoder motsDePasse;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void leTicketEtLaConsultationSeRejoignentDansLesDeuxOrdres() throws Exception {
        String accueil = compte("RECEPTIONNISTE", "separe-accueil"), medecin = compte("MEDECIN", "separe-medecin"), confrere = compte("MEDECIN", "separe-confrere"),
                caisse = compte("CAISSIER", "separe-caisse");
        int motif = motif("Consultation séparée");
        long awa = connu(accueil, motif, "Awa Séparée", "76110001"), issa = connu(accueil, motif, "Issa Séparé", "76110002"), oumar = connu(accueil, motif, "Oumar Séparé", "76110003");

        // L'accueil retrouve le réseau le premier, puis le médecin.
        long ticket = ticket(accueil, awa, motif, 0).get("id").asLong();
        assertEquals(ticket, consultation(medecin, awa, 20).get("ticketId").asLong());
        assertEquals("En consultation", etat(ticket));
        // Ce que la caisse avait écrit de plus sur le même ticket est gardé.
        JsonNode deLaCaisse = lire(differe(caisse, "/api/receptionniste/ticket/Creer", Map.of("motifConsultation", Map.of("id", motif), "patientId", awa, "tel", "",
                "description", "Fièvre depuis hier"), 3).andExpect(status().isCreated()));
        assertEquals(ticket, deLaCaisse.get("id").asLong());
        assertEquals("Fièvre depuis hier", jdbc.queryForObject("select description from ticket where id = ?", String.class, ticket));

        // Le médecin d'abord : à l'arrivée du ticket, le patient n'est pas remis dans la file.
        JsonNode vue = consultation(medecin, issa, 20);
        assertTrue(vue.get("ticketId").isNull());
        JsonNode arrive = ticket(accueil, issa, motif, 0);
        assertEquals("En consultation", arrive.get("etat").asText());
        assertEquals(arrive.get("id").asLong(), jdbc.queryForObject("select ticket_id from consultation where id = ?", Long.class, vue.get("id").asInt()));
        assertEquals("separe-medecin@example.test", jdbc.queryForObject("select u.email from ticket t join utilisateur u on u.id = t.prisencharge_user_id where t.id = ?",
                String.class, arrive.get("id").asLong()));

        // Un confrère a déjà pris le ticket : la consultation faite sans réseau est gardée quand même, sans ticket.
        long pris = ticket(accueil, oumar, motif, 0).get("id").asLong();
        jdbc.update("update ticket set etat = 'En cours', prisencharge_user_id = (select id from utilisateur where email = 'separe-confrere@example.test') where id = ?", pris);
        assertTrue(consultation(medecin, oumar, 20).get("ticketId").isNull());
        assertEquals("En cours", etat(pris));

        // Le lendemain, un nouveau ticket est une nouvelle visite.
        assertEquals("En Attente", ticket(accueil, issa, motif, 26 * 60).get("etat").asText());
        assertNotNull(confrere);
        fermer();
    }

    @Test
    void unNouveauPatientNoteSurDeuxPostesGardeUneSeuleFicheEtUnSeulTicket() throws Exception {
        String accueil = compte("RECEPTIONNISTE", "nouveau-accueil"), caisse = compte("CAISSIER", "nouveau-caisse"), medecin = compte("MEDECIN", "nouveau-medecin");
        int motif = motif("Consultation nouveau"), autreMotif = motif("Pansement nouveau");

        // Accueil puis caisse : le nom recopié du ticket n'est pas écrit pareil, le numéro non plus.
        JsonNode a = rapide(accueil, "Fatoumata Traoré", "76 22 00 01", motif, 0), b = rapide(caisse, "TRAORE Fatoumata", "+223 76220001", motif, 5);
        assertEquals(a.get("id").asLong(), b.get("id").asLong(), "Un seul ticket");
        long patient = b.at("/patientAccueil/id").asLong();
        assertEquals(a.at("/patientAccueil/id").asLong(), patient, "Une seule fiche");
        differe(caisse, "/api/caisse/patients/" + patient + "/encaissements", Map.of("mode", "ESPECES", "reference", UUID.randomUUID().toString(),
                "lignes", List.of(Map.of("source", "VISITE", "id", b.get("id").asLong(), "montant", 2000))), 6).andExpect(status().is2xxSuccessful());
        assertEquals(true, jdbc.queryForObject("select est_paye from ticket where id = ?", Boolean.class, a.get("id").asLong()));

        // Le médecin inscrit lui-même le nouveau patient, sans droit sur les tickets ; l'accueil arrive après.
        JsonNode fiche = lire(differe(medecin, "/api/medecin/patients/rapide", Map.of("nomComplet", "Moussa Keïta", "tel", "66220002"), 10).andExpect(status().isCreated()));
        JsonNode vue = consultation(medecin, fiche.get("id").asLong(), 12);
        JsonNode ticket = rapide(accueil, "Moussa Keita", "66 22 00 02", motif, 1);
        assertEquals(fiche.get("id").asLong(), ticket.at("/patientAccueil/id").asLong());
        assertEquals("En consultation", ticket.get("etat").asText());
        assertEquals(ticket.get("id").asLong(), jdbc.queryForObject("select ticket_id from consultation where id = ?", Long.class, vue.get("id").asInt()));
        differe(medecin, "/api/medecin/patients/rapide", Map.of("nomComplet", "Keita", "tel", "66220002"), 10).andExpect(status().isBadRequest());
        differe(caisse, "/api/medecin/patients/rapide", Map.of("nomComplet", "Moussa Keita", "tel", ""), 10).andExpect(status().isBadRequest());

        // Le frère venu avec le même téléphone, un autre motif, une visite déjà passée : rien n'est mélangé.
        JsonNode frere = rapide(accueil, "Adama Keita", "66220002", motif, 3);
        assertNotEquals(fiche.get("id").asLong(), frere.at("/patientAccueil/id").asLong());
        assertNotEquals(ticket.get("id").asLong(), ticket(caisse, fiche.get("id").asLong(), autreMotif, 4).get("id").asLong());
        assertNotEquals(ticket.get("id").asLong(), ticket(caisse, fiche.get("id").asLong(), motif, 5 * 60).get("id").asLong());
        // Un même employé qui fait deux tickets l'a voulu.
        assertNotEquals(frere.get("id").asLong(), ticket(accueil, frere.at("/patientAccueil/id").asLong(), motif, 5).get("id").asLong());
        // Sans coupure, rien ne change : l'accueil voit les fiches existantes et décide.
        JsonNode enLigne = lire(appel(accueil, "/api/receptionniste/ticket/rapide", Map.of("nomComplet", "Fatoumata Traoré", "tel", "76220001", "motifConsultationId", motif), null)
                .andExpect(status().isCreated()));
        assertNotEquals(patient, enLigne.at("/patientAccueil/id").asLong());
        fermer();
    }

    // ---------------------------------------------------------------- outils

    /** Patient enregistré avant la coupure, sans visite ouverte. */
    private long connu(String accueil, int motif, String nom, String tel) throws Exception {
        JsonNode t = lire(appel(accueil, "/api/receptionniste/ticket/rapide", Map.of("nomComplet", nom, "tel", tel, "motifConsultationId", motif), null).andExpect(status().isCreated()));
        jdbc.update("update ticket set etat = 'Traiter' where id = ?", t.get("id").asLong());
        return t.at("/patientAccueil/id").asLong();
    }

    private JsonNode ticket(String jeton, long patient, int motif, int minutes) throws Exception {
        return lire(differe(jeton, "/api/receptionniste/ticket/Creer", Map.of("motifConsultation", Map.of("id", motif), "patientId", patient, "tel", "", "description", ""), minutes)
                .andExpect(status().isCreated()));
    }

    private JsonNode rapide(String jeton, String nom, String tel, int motif, int minutes) throws Exception {
        return lire(differe(jeton, "/api/receptionniste/ticket/rapide", Map.of("nomComplet", nom, "tel", tel, "motifConsultationId", motif, "description", ""), minutes)
                .andExpect(status().isCreated()));
    }

    private JsonNode consultation(String jeton, long patient, int minutes) throws Exception {
        return lire(differe(jeton, "/api/medecin/Consultation/ajouter", Map.of("patient", Map.of("id", patient), "description", "Aucun", "note", "Fièvre"), minutes)
                .andExpect(status().isCreated()));
    }

    private String etat(long ticket) { return jdbc.queryForObject("select etat from ticket where id = ?", String.class, ticket); }
    /** Hors de la file des autres essais, qui partagent cette base. */
    private void fermer() { jdbc.update("update ticket set etat = 'Traiter' where etat <> 'Traiter'"); }

    /** Saisie gardée pendant la coupure, faite tant de minutes après son début. */
    private ResultActions differe(String jeton, String chemin, Object corps, int minutes) throws Exception {
        return appel(jeton, chemin, corps, COUPURE.plus(Duration.ofMinutes(minutes)));
    }

    private ResultActions appel(String jeton, String chemin, Object corps, Instant quand) throws Exception {
        var requete = post(chemin).header(HttpHeaders.AUTHORIZATION, jeton).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(corps));
        if (quand != null) requete.header("Idempotency-Key", UUID.randomUUID().toString()).header("X-Saisi-Le", quand.toString());
        return mvc.perform(requete);
    }

    private JsonNode lire(ResultActions resultat) throws Exception {
        return json.readTree(resultat.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }

    private int motif(String nom) {
        MotifConsultation m = new MotifConsultation();
        m.setNom(nom);
        m.setPrix(2000);
        return motifs.save(m).getId();
    }

    private String compte(String role, String identifiant) throws Exception {
        Utilisateur u = new Utilisateur();
        u.setNom(Character.toUpperCase(identifiant.charAt(0)) + identifiant.substring(1));
        u.setPrenom("Prénom");
        u.setEmail(identifiant + "@example.test");
        u.setPassword(motsDePasse.encode("mdp-" + identifiant));
        u.setRoleType(roles.findByNom(role).orElseThrow());
        utilisateurs.save(u);
        return "Bearer " + lire(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", identifiant + "@example.test", "password", "mdp-" + identifiant)))).andExpect(status().isOk())).get("token").asText();
    }
}
