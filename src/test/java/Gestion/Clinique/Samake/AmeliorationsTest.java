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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Agenda des médecins, médecin demandé sur le ticket, comptes désactivés, stock, admission corrigée, certificats. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:keneyaso-ameliorations;MODE=MySQL", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop", "keneyaso.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "keneyaso.admin.email=admin-amelioration@example.test", "keneyaso.admin.password=test-admin-password", "keneyaso.mail.enabled=false"})
@AutoConfigureMockMvc
@org.springframework.test.context.TestExecutionListeners(org.springframework.test.context.support.DependencyInjectionTestExecutionListener.class)
class AmeliorationsTest {
    private static final LocalDate DEMAIN = LocalDate.now(java.time.ZoneId.of("Africa/Bamako")).plusDays(1);
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private RoleRepository roles;
    @Autowired private UtilisateurRepository utilisateurs;
    @Autowired private MotifConsultationRepository motifs;
    @Autowired private RendezVousRepository rendezVous;
    @Autowired private Gestion.Clinique.Samake.Repository.TypeAnalyseRepository typesAnalyse;
    @Autowired private PasswordEncoder motsDePasse;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Test
    void uneHeureNeSeDonneQuUneFois() throws Exception {
        String accueil = compte("RECEPTIONNISTE", "accueil-agenda"), medecin = compte("MEDECIN", "agenda-a"), autre = compte("MEDECIN", "agenda-b");
        long dr = id("agenda-a"), dr2 = id("agenda-b"), awa = patient("Awa"), moussa = patient("Moussa");

        // Un médecin publie ses heures, pas celles d'un confrère ; l'accueil publie celles de tous.
        Map<String, Object> plage = Map.of("medecinId", dr, "jour", DEMAIN, "debut", "08:00", "fin", "10:00");
        appel(autre, post("/api/agenda/plages"), plage).andExpect(status().isForbidden());
        appel(medecin, post("/api/agenda/plages"), plage).andExpect(status().isCreated()).andExpect(jsonPath("$.creees").value(1));
        appel(accueil, post("/api/agenda/plages"), plage).andExpect(status().isConflict());
        // Des heures déjà finies ne s'enregistrent pas en silence.
        if (java.time.LocalTime.now(java.time.ZoneId.of("Africa/Bamako")).isAfter(java.time.LocalTime.of(0, 20)))
            appel(medecin, post("/api/agenda/plages"), Map.of("medecinId", dr, "jour", DEMAIN.minusDays(1), "debut", "00:00", "fin", "00:15"))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value(containsString("déjà passées")));
        appel(accueil, post("/api/agenda/plages"), Map.of("medecinId", dr2, "jour", DEMAIN, "jusquau", DEMAIN.plusDays(13),
                "jours", List.of("MONDAY", "WEDNESDAY"), "debut", "14:00", "fin", "17:00"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.creees").value(4));

        JsonNode rdv = lire(appel(accueil, post("/api/agenda/rendez-vous"), rdv(dr, awa, "08:30", false)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.statut").value("Confirmé")).andExpect(jsonPath("$.horsPlanning").value(false)));
        appel(accueil, post("/api/agenda/rendez-vous"), rdv(dr, moussa, "08:45", false)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("déjà prise")));
        appel(accueil, post("/api/agenda/rendez-vous"), rdv(dr2, awa, "08:30", true)).andExpect(status().isConflict());
        appel(accueil, post("/api/agenda/rendez-vous"), rdv(dr, moussa, "12:00", false)).andExpect(status().is(422));
        appel(accueil, post("/api/agenda/rendez-vous"), rdv(dr, moussa, "12:00", true)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.horsPlanning").value(true));
        Map<String, Object> hier = new HashMap<>(rdv(dr, moussa, "08:00", true));
        hier.put("jour", DEMAIN.minusDays(2));
        appel(accueil, post("/api/agenda/rendez-vous"), hier).andExpect(status().isBadRequest());

        appel(accueil, get("/api/agenda/heures?medecinId=" + dr + "&jour=" + DEMAIN), null).andExpect(jsonPath("$.heures.length()").value(4))
                .andExpect(jsonPath("$.heures[0].etat").value("LIBRE")).andExpect(jsonPath("$.heures[1].etat").value("PRIS"));

        // La plage ne disparaît pas sous les pieds d'un patient ; après annulation, l'heure est de nouveau libre.
        long plageId = lire(appel(medecin, get("/api/agenda?du=" + DEMAIN + "&au=" + DEMAIN + "&medecinId=" + dr), null)
                .andExpect(jsonPath("$.rendezVous.length()").value(2)).andExpect(jsonPath("$.plages[0].rendezVous").value(1)))
                .get("plages").get(0).get("id").asLong();
        appel(medecin, delete("/api/agenda/plages/" + plageId), null).andExpect(status().isConflict());
        String chemin = "/api/agenda/rendez-vous/" + rdv.get("id").asInt();
        appel(accueil, put(chemin + "/annuler"), Map.of("motif", " ")).andExpect(status().isBadRequest());
        appel(accueil, put(chemin + "/absent"), Map.of()).andExpect(status().isConflict());
        appel(accueil, put(chemin + "/rappel"), Map.of()).andExpect(jsonPath("$.rappelePar").value(notNullValue()));
        appel(accueil, put(chemin + "/annuler"), Map.of("motif", "Voyage")).andExpect(jsonPath("$.statut").value("Annulé"));
        appel(accueil, post("/api/agenda/rendez-vous"), rdv(dr, moussa, "08:30", false)).andExpect(status().isCreated());
        appel(accueil, get("/api/agenda/patients/" + awa), null).andExpect(jsonPath("$[0].motifAnnulation").value("Voyage"));

        // Un caissier n'a rien à faire dans l'agenda.
        appel(compte("CAISSIER", "caisse-agenda"), get("/api/agenda"), null).andExpect(status().isForbidden());
    }

    @Test
    void arriveeDuPatientCreeLeTicketDeSonMedecin() throws Exception {
        String accueil = compte("RECEPTIONNISTE", "accueil-arrivee"), a = compte("MEDECIN", "arrivee-a"), b = compte("MEDECIN", "arrivee-b");
        long drA = id("arrivee-a"), patient = patient("Fatou");
        int motif = motif("Consultation arrivée");
        int r = lire(appel(accueil, post("/api/agenda/rendez-vous"), rdv(drA, patient, "09:00", true)).andExpect(status().isCreated())).get("id").asInt();
        String arrivee = "/api/agenda/rendez-vous/" + r + "/arrivee";
        appel(accueil, put(arrivee), Map.of("motifConsultationId", motif)).andExpect(status().isConflict());
        var entite = rendezVous.findById(r).orElseThrow();
        entite.setJour(DEMAIN.minusDays(1));
        rendezVous.save(entite);
        appel(accueil, put(arrivee), Map.of()).andExpect(status().isBadRequest());
        long ticket = lire(appel(accueil, put(arrivee), Map.of("motifConsultationId", motif)).andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("Venu"))).get("ticketId").asLong();
        assertEquals(ticket, lire(appel(accueil, put(arrivee), Map.of("motifConsultationId", motif)).andExpect(status().isOk())).get("ticketId").asLong(),
                "Un double clic ne crée pas deux tickets");

        // « Patient suivant » : le ticket demandé pour le Dr A ne part pas chez le Dr B.
        appel(b, put("/api/medecin/ticket/suivant"), Map.of()).andExpect(status().is4xxClientError());
        appel(a, get("/api/personnel/medecins"), null).andExpect(jsonPath("$[?(@.id == " + drA + ")].enAttente", contains(1)))
                .andExpect(jsonPath("$[0].email").doesNotExist());
        appel(a, put("/api/medecin/ticket/suivant"), Map.of()).andExpect(status().isOk()).andExpect(jsonPath("$.id").value((int) ticket));
    }

    @Test
    void compteDesactiveNeSeConnectePlus() throws Exception {
        String admin = login("admin-amelioration@example.test", "test-admin-password"), m = compte("MEDECIN", "parti");
        long dr = id("parti"), patient = patient("Oumar");
        appel(m, get("/api/agenda"), null).andExpect(status().isOk());
        appel(admin, put("/api/admin/utilisateurs/" + dr + "/acces?actif=false"), null).andExpect(status().isOk());
        appel(m, get("/api/agenda"), null).andExpect(status().is4xxClientError());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"parti@example.test\",\"password\":\"mdp-parti\"}")).andExpect(status().isUnauthorized());
        appel(admin, post("/api/agenda/rendez-vous"), rdv(dr, patient, "09:00", true)).andExpect(status().isBadRequest());
        appel(admin, put("/api/admin/utilisateurs/" + id("admin-amelioration") + "/acces?actif=false"), null).andExpect(status().isBadRequest());
        appel(admin, put("/api/admin/utilisateurs/" + dr + "/acces?actif=true"), null).andExpect(status().isOk());
        login("parti@example.test", "mdp-parti");
    }

    @Test
    void sortiesDeStockEtInventaire() throws Exception {
        String pharmacien = compte("PHARMACIEN", "pharma-stock"), medecin = compte("MEDECIN", "sans-stock");
        long lot = lire(appel(pharmacien, post("/api/pharmacie/lots"), Map.of("produit", "Paracétamol", "presentation", "Boîte de 20", "numeroLot", "L1",
                "peremption", DEMAIN.plusDays(200), "quantite", 50)).andExpect(status().isCreated())).get("id").asLong();
        String base = "/api/pharmacie/lots/" + lot;
        appel(medecin, post(base + "/sortie"), Map.of("type", "CASSE", "quantite", 1)).andExpect(status().isForbidden());
        appel(pharmacien, post(base + "/sortie"), Map.of("type", "PERIME", "quantite", 1)).andExpect(status().isConflict());
        appel(pharmacien, post(base + "/sortie"), Map.of("type", "PERTE", "quantite", 1)).andExpect(status().isBadRequest());
        appel(pharmacien, post(base + "/sortie"), Map.of("type", "CASSE", "quantite", 51)).andExpect(status().isConflict());
        appel(pharmacien, post(base + "/sortie"), Map.of("type", "CASSE", "quantite", 5)).andExpect(status().isOk()).andExpect(jsonPath("$.disponible").value(45));
        appel(pharmacien, post(base + "/inventaire"), Map.of("compte", 40, "attendu", 50)).andExpect(status().isConflict());
        appel(pharmacien, post(base + "/inventaire"), Map.of("compte", 47, "attendu", 45)).andExpect(status().isOk()).andExpect(jsonPath("$.disponible").value(47));
        appel(pharmacien, get("/api/pharmacie/mouvements?recherche=parac"), null).andExpect(jsonPath("$[0].variation").value(2))
                .andExpect(jsonPath("$[0].stockApres").value(47)).andExpect(jsonPath("$[1].variation").value(-5));
    }

    @Test
    void admissionCorrigeeEtCompteRenduDeSortie() throws Exception {
        String admin = login("admin-amelioration@example.test", "test-admin-password");
        compte("MEDECIN", "referent");
        long dr = id("referent"), patient = patient("Kadia");
        var plan = lire(appel(admin, post("/api/hospitalisation/unites"), Map.of("nom", "Médecine")).andExpect(status().isCreated()));
        plan = lire(appel(admin, post("/api/hospitalisation/chambres"), Map.of("uniteId", plan.get("unites").get(0).get("id").asLong(), "numero", "1",
                "tarifNuitee", 5000, "nombreLits", 1)).andExpect(status().isCreated()));
        long lit = plan.get("unites").get(0).get("chambres").get(0).get("lits").get(0).get("id").asLong();
        long sejour = lire(appel(admin, post("/api/hospitalisation/sejours"), Map.of("patientId", patient, "litId", lit, "motif", "Paludisme", "medecinId", dr))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.medecinReferent").value("Dr Prénom Referent"))).get("id").asLong();
        String chemin = "/api/hospitalisation/sejours/" + sejour;
        appel(admin, get(chemin + "/compte-rendu"), null).andExpect(status().isConflict());
        appel(admin, put(chemin), Map.of("motif", "Paludisme grave", "medecinReferent", "Dr Extérieur", "sortiePrevue", DEMAIN))
                .andExpect(status().isOk()).andExpect(jsonPath("$.medecinReferent").value("Dr Extérieur")).andExpect(jsonPath("$.medecinId").value(nullValue()));
        appel(admin, put(chemin), Map.of("motif", "Paludisme grave", "medecinId", dr, "sortiePrevue", DEMAIN.minusDays(3))).andExpect(status().isBadRequest());
        appel(admin, put(chemin), Map.of("motif", "Paludisme grave", "medecinId", dr)).andExpect(jsonPath("$.medecinId").value((int) dr));
        appel(admin, post(chemin + "/sortie"), Map.of("mode", "DOMICILE", "resume", "Guérie. Contrôle dans 7 jours.")).andExpect(status().isOk());
        appel(admin, put(chemin), Map.of("motif", "Autre")).andExpect(status().isConflict());
        pdf(admin, chemin + "/compte-rendu");
    }

    @Test
    void certificatsEtVisitesPrecedentes() throws Exception {
        String admin = login("admin-amelioration@example.test", "test-admin-password");
        String a = compte("MEDECIN", "certif-a"), b = compte("MEDECIN", "certif-b"), accueil = compte("RECEPTIONNISTE", "certif-accueil");
        long patient = patient("Salif");
        String longue = "Fièvre depuis trois jours. ".repeat(100).strip();
        appel(a, post("/api/medecin/Consultation/ajouter"), Map.of("patient", Map.of("id", patient), "description", "HTA", "note", longue)).andExpect(status().isCreated());
        appel(b, get("/api/medecin/Consultation/patient/" + patient), null).andExpect(jsonPath("$.visites[0].note").value(longue)).andExpect(jsonPath("$.masquees").value(0));
        appel(admin, get("/api/medecin/Consultation/patient/" + patient), null).andExpect(jsonPath("$.visites").isEmpty()).andExpect(jsonPath("$.masquees").value(1));

        Map<String, Object> repos = Map.of("type", "ARRET_TRAVAIL", "patientId", patient, "texte", "Son état nécessite un repos.", "debut", DEMAIN, "jours", 3);
        appel(accueil, post("/api/documents-medicaux"), repos).andExpect(status().isForbidden());
        appel(admin, post("/api/documents-medicaux"), repos).andExpect(status().isForbidden());
        appel(a, post("/api/documents-medicaux"), Map.of("type", "ARRET_TRAVAIL", "patientId", patient, "texte", "Repos")).andExpect(status().isBadRequest());
        appel(a, post("/api/documents-medicaux"), Map.of("type", "REFERENCE", "patientId", patient, "texte", "Cher confrère")).andExpect(status().isBadRequest());
        long piece = lire(appel(a, post("/api/documents-medicaux"), repos).andExpect(status().isCreated())
                .andExpect(jsonPath("$.fin").value(DEMAIN.plusDays(2).toString()))).get("id").asLong();
        pdf(a, "/api/documents-medicaux/" + piece + "/pdf");
        appel(admin, get("/api/documents-medicaux/" + piece + "/pdf"), null).andExpect(status().isForbidden());
        appel(admin, get("/api/documents-medicaux/patients/" + patient), null).andExpect(jsonPath("$").isEmpty());
        appel(b, post("/api/documents-medicaux/" + piece + "/annuler"), Map.of("motif", "x")).andExpect(status().isForbidden());
        appel(a, post("/api/documents-medicaux/" + piece + "/annuler"), Map.of("motif", "Erreur de date")).andExpect(jsonPath("$.annule").value(true));
        pdf(a, "/api/documents-medicaux/" + piece + "/pdf");
    }

    /** Le médecin dit sa consigne, l'équipe l'écoute, demande une précision, puis note le soin fait. */
    @Test
    void consigneVocaleDuMedecinAuSoinFait() throws Exception {
        String admin = login("admin-amelioration@example.test", "test-admin-password");
        String medecin = compte("MEDECIN", "voix-medecin"), confrere = compte("MEDECIN", "voix-confrere");
        String infirmier = compte("INFIRMIER", "voix-infirmier"), accueil = compte("RECEPTIONNISTE", "voix-accueil");
        long patient = patient("Kadiatou");
        byte[] son = new byte[4000];
        son[0] = 0x1A; son[1] = 0x45; son[2] = (byte) 0xDF; son[3] = (byte) 0xA3;
        String audio = java.util.Base64.getEncoder().encodeToString(son);
        String base = "/api/soins/consignes";

        appel(infirmier, post(base), Map.of("patientId", patient, "texte", "Pansement")).andExpect(status().isForbidden());
        appel(medecin, post(base), Map.of("patientId", patient)).andExpect(status().isBadRequest());
        appel(medecin, post(base), Map.of("patientId", patient, "audio", java.util.Base64.getEncoder().encodeToString(new byte[4000]), "type", "audio/webm"))
                .andExpect(status().isUnsupportedMediaType());
        long id = lire(appel(medecin, post(base), Map.of("patientId", patient, "audio", audio, "type", "audio/webm;codecs=opus", "dureeSecondes", 12, "urgente", true))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.etat").value("A_ECOUTER")).andExpect(jsonPath("$.vocale").value(true))).get("id").asLong();

        // L'équipe l'entend ; l'accueil et l'administration, non.
        appel(infirmier, get(base), null).andExpect(jsonPath("$[?(@.id == " + id + ")].urgente", contains(true)));
        appel(infirmier, get(base + "/" + id + "/audio"), null).andExpect(jsonPath("$.contenu").value(audio)).andExpect(jsonPath("$.type").value("audio/webm;codecs=opus"));
        appel(accueil, get(base), null).andExpect(status().isForbidden());
        appel(admin, get(base), null).andExpect(jsonPath("$").isEmpty());
        appel(admin, get(base + "/" + id + "/audio"), null).andExpect(status().isForbidden());
        appel(infirmier, get("/api/tableau-de-bord/a-traiter"), null).andExpect(jsonPath("$[?(@.cle == 'consignes')].valeur", contains(1)));

        // Pas claire : la question revient au médecin, qui laisse une nouvelle consigne à la place.
        appel(infirmier, post(base + "/" + id + "/reponse"), Map.of("comprise", false)).andExpect(status().isBadRequest());
        appel(infirmier, post(base + "/" + id + "/reponse"), Map.of("comprise", false, "commentaire", "Quelle jambe ?")).andExpect(jsonPath("$.etat").value("A_PRECISER"));
        appel(medecin, get("/api/tableau-de-bord/a-traiter"), null).andExpect(jsonPath("$[?(@.cle == 'consignes-preciser')].valeur", contains(1)));
        appel(confrere, post(base), Map.of("patientId", patient, "texte", "Jambe droite", "remplaceId", id)).andExpect(status().isForbidden());
        long suite = lire(appel(medecin, post(base), Map.of("patientId", patient, "texte", "Jambe droite", "remplaceId", id)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.vocale").value(false))).get("id").asLong();
        appel(infirmier, post(base + "/" + id + "/faite"), Map.of()).andExpect(status().isConflict());
        appel(infirmier, post(base + "/" + suite + "/reponse"), Map.of("comprise", true)).andExpect(jsonPath("$.etat").value("COMPRISE"))
                .andExpect(jsonPath("$.ecouteePar").value("Prénom Voix-infirmier"));
        appel(infirmier, post(base + "/" + suite + "/faite"), Map.of("texte", "Pansement refait")).andExpect(jsonPath("$.etat").value("FAITE"));
        appel(infirmier, post(base + "/" + suite + "/faite"), Map.of()).andExpect(status().isConflict());
        appel(medecin, post(base + "/" + suite + "/annuler"), Map.of("motif", "Erreur")).andExpect(status().isConflict());
        appel(medecin, get(base + "/patients/" + patient), null).andExpect(jsonPath("$.length()").value(2));
    }

    /** L'équipe répond de vive voix, le médecin écoute et précise, l'équipe doit réécouter avant de faire le soin. */
    @Test
    void reponsesVocalesEntreLEquipeEtLeMedecin() throws Exception {
        String admin = login("admin-amelioration@example.test", "test-admin-password");
        String medecin = compte("MEDECIN", "echo-medecin"), garde = compte("MEDECIN", "echo-garde");
        String infirmier = compte("INFIRMIER", "echo-infirmier"), accueil = compte("RECEPTIONNISTE", "echo-accueil");
        long patient = patient("Assitan");
        byte[] son = new byte[3000];
        son[0] = 0x1A; son[1] = 0x45; son[2] = (byte) 0xDF; son[3] = (byte) 0xA3; son[2999] = 7;
        String audio = java.util.Base64.getEncoder().encodeToString(son), base = "/api/soins/consignes";
        long id = lire(appel(medecin, post(base), Map.of("patientId", patient, "texte", "Refaire le pansement")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.messages").isEmpty())).get("id").asLong();
        String c = base + "/" + id;

        appel(accueil, post(c + "/messages"), Map.of("texte", "x")).andExpect(status().isForbidden());
        appel(admin, post(c + "/messages"), Map.of("texte", "x")).andExpect(status().isForbidden());
        appel(infirmier, post(c + "/messages"), Map.of()).andExpect(status().isBadRequest());
        appel(infirmier, post(c + "/messages"), Map.of("audio", java.util.Base64.getEncoder().encodeToString(new byte[3000]))).andExpect(status().isUnsupportedMediaType());

        // Question dite de vive voix : le soin attend le médecin, qui l'entend.
        JsonNode question = lire(appel(infirmier, post(c + "/reponse"), Map.of("comprise", false, "audio", audio, "type", "audio/webm", "dureeSecondes", 8))
                .andExpect(jsonPath("$.etat").value("A_PRECISER")).andExpect(jsonPath("$.messages[0].vocale").value(true))
                .andExpect(jsonPath("$.messages[0].duMedecin").value(false)).andExpect(jsonPath("$.messages[0].lu").value(false)));
        String sonQuestion = base + "/messages/" + question.get("messages").get(0).get("id").asLong() + "/audio";
        appel(medecin, get(sonQuestion), null).andExpect(jsonPath("$.contenu").value(audio));
        appel(admin, get(sonQuestion), null).andExpect(status().isForbidden());
        appel(accueil, get(sonQuestion), null).andExpect(status().isForbidden());
        appel(medecin, get("/api/tableau-de-bord/a-traiter"), null).andExpect(jsonPath("$[?(@.cle == 'consignes-preciser')].valeur", contains(1)))
                .andExpect(jsonPath("$[?(@.cle == 'consignes-reponses')]").isEmpty());

        // Le médecin de garde peut répondre à la place de son confrère ; l'équipe doit alors écouter de nouveau.
        appel(garde, post(c + "/messages"), Map.of("audio", audio, "dureeSecondes", 5)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.etat").value("A_ECOUTER")).andExpect(jsonPath("$.messages[1].duMedecin").value(true))
                .andExpect(jsonPath("$.messages[0].lu").value(true)).andExpect(jsonPath("$.messages[1].auteur").value("Prénom Echo-garde"));
        appel(infirmier, post(c + "/reponse"), Map.of("comprise", true)).andExpect(jsonPath("$.etat").value("COMPRISE"));

        // Compte rendu vocal avec « Soin fait » : le médecin a une réponse à écouter, puis plus rien une fois lue.
        appel(infirmier, post(c + "/faite"), Map.of("texte", "Plaie propre", "audio", audio, "dureeSecondes", 4)).andExpect(jsonPath("$.etat").value("FAITE"))
                .andExpect(jsonPath("$.messages.length()").value(3)).andExpect(jsonPath("$.messages[2].texte").value("Plaie propre"));
        appel(medecin, get("/api/tableau-de-bord/a-traiter"), null).andExpect(jsonPath("$[?(@.cle == 'consignes-reponses')].valeur", contains(1)));
        appel(garde, get("/api/tableau-de-bord/a-traiter"), null).andExpect(jsonPath("$[?(@.cle == 'consignes-reponses')]").isEmpty());
        appel(medecin, post(c + "/messages"), Map.of("texte", "Merci")).andExpect(status().isConflict());
        appel(infirmier, post(c + "/lue"), Map.of()).andExpect(status().isForbidden());
        appel(medecin, post(c + "/lue"), Map.of()).andExpect(jsonPath("$.messages[2].lu").value(true));
        appel(medecin, get("/api/tableau-de-bord/a-traiter"), null).andExpect(jsonPath("$[?(@.cle == 'consignes-reponses')]").isEmpty());
        appel(medecin, get(base), null).andExpect(jsonPath("$[?(@.id == " + id + ")].messages.length()", contains(3)));
    }

    /** Payé en deux fois : le second reçu ne montre que ce qui restait à payer, et tous les reçus du patient se retrouvent. */
    @Test
    void recuSansCeQuiEtaitDejaPayeEtTousLesRecusDuPatient() throws Exception {
        String caissier = compte("CAISSIER", "recus-caissier"), infirmier = compte("INFIRMIER", "recus-infirmier"), medecin = compte("MEDECIN", "recus-medecin");
        long patient = patient("Sitan");
        int motif = motif("Consultation reçus");
        long t = lire(appel(caissier, post("/api/receptionniste/ticket/Creer"), Map.of("patientId", patient, "tel", "76000001", "description", "",
                "motifConsultation", Map.of("id", motif))).andExpect(status().is2xxSuccessful())).get("id").asLong();
        String base = "/api/caisse/patients/" + patient;
        JsonNode premier = lire(payer(caissier, patient, t, 2000).andExpect(status().isOk()).andExpect(jsonPath("$.lignes[0].details.length()").value(1)));

        // Un acte s'ajoute après le paiement : seul lui est à payer, à la caisse comme sur le reçu.
        int type = analyse("Glycémie reçus", 3500);
        int consultation = lire(appel(medecin, post("/api/medecin/Consultation/ajouter"), Map.of("ticketId", t, "patient", Map.of("id", patient),
                "description", "Aucun", "note", "Fièvre")).andExpect(status().isCreated())).get("id").asInt();
        appel(medecin, post("/api/laboratoire/demandes"), Map.of("consultationId", consultation, "typeId", type)).andExpect(status().is2xxSuccessful());
        appel(caissier, get(base), null).andExpect(jsonPath("$.dettes[0].reste").value(3500)).andExpect(jsonPath("$.dettes[0].elements.length()").value(2))
                .andExpect(jsonPath("$.dettes[0].aPayer.length()").value(1)).andExpect(jsonPath("$.dettes[0].aPayer[0].libelle").value(containsString("Glycémie")));
        payer(caissier, patient, t, 1500).andExpect(jsonPath("$.lignes[0].details.length()").value(1)).andExpect(jsonPath("$.lignes[0].details[0].montant").value(3500))
                .andExpect(jsonPath("$.lignes[0].montant").value(1500)).andExpect(jsonPath("$.lignes[0].resteApres").value(2000));
        payer(caissier, patient, t, 2000).andExpect(jsonPath("$.lignes[0].details[0].libelle").value(containsString("(solde)")))
                .andExpect(jsonPath("$.lignes[0].details[0].montant").value(2000)).andExpect(jsonPath("$.lignes[0].resteApres").value(0));

        appel(infirmier, get(base + "/recus"), null).andExpect(status().isForbidden());
        appel(caissier, get(base + "/recus"), null).andExpect(jsonPath("$.recus.length()").value(3)).andExpect(jsonPath("$.total").value(5500))
                .andExpect(jsonPath("$.totalDu").value(0)).andExpect(jsonPath("$.autres").isEmpty());
        // Il ne doit plus rien : la recherche le retrouve quand même.
        appel(caissier, get("/api/caisse/recus/patients?recherche=sitan"), null).andExpect(jsonPath("$[0].id").value((int) patient));
        appel(caissier, get("/api/caisse/recus/patients?recherche=inconnu%25"), null).andExpect(jsonPath("$").isEmpty());
        // Le premier reçu n'a pas changé.
        appel(caissier, get("/api/caisse/recus/" + premier.get("id").asLong()), null).andExpect(jsonPath("$.lignes[0].details[0].libelle").value("Consultation reçus"));
    }

    private ResultActions payer(String caissier, long patient, long ticket, int montant) throws Exception {
        return appel(caissier, post("/api/caisse/patients/" + patient + "/encaissements"), Map.of("mode", "ESPECES", "reference", java.util.UUID.randomUUID().toString(),
                "lignes", List.of(Map.of("source", "VISITE", "id", ticket, "montant", montant))));
    }

    /** Travail du médecin et de la caisse pendant une coupure : tout arrive à son heure réelle, une seule fois. */
    @Test
    void consultationEtEncaissementFaitsHorsConnexion() throws Exception {
        String accueil = compte("RECEPTIONNISTE", "coupure-accueil"), medecin = compte("MEDECIN", "coupure-medecin");
        long patient = patient("Bintou");
        int motif = motif("Consultation coupure");
        java.time.Instant hier = java.time.Instant.now().minus(java.time.Duration.ofHours(20)).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        String cleTicket = java.util.UUID.randomUUID().toString();
        Map<String, Object> ticket = Map.of("patientId", patient, "tel", "76000000", "description", "", "motifConsultation", Map.of("id", motif));
        long t = lire(differe(accueil, "/api/receptionniste/ticket/Creer", ticket, cleTicket, hier).andExpect(status().is2xxSuccessful())).get("id").asLong();
        assertEquals(t, lire(differe(accueil, "/api/receptionniste/ticket/Creer", ticket, cleTicket, hier)).get("id").asLong(), "Le renvoi ne crée pas un second ticket");

        var ligne = Map.of("source", "VISITE", "id", t, "montant", 2000);
        var paiement = Map.of("mode", "ESPECES", "reference", java.util.UUID.randomUUID().toString(), "lignes", List.of(ligne));
        String clePaiement = java.util.UUID.randomUUID().toString();
        JsonNode recu = lire(differe(accueil, "/api/caisse/patients/" + patient + "/encaissements", paiement, clePaiement, hier.plusSeconds(60)).andExpect(status().is2xxSuccessful()));
        assertEquals(hier.plusSeconds(60), java.time.Instant.parse(recu.get("emisLe").asText()), "Le reçu porte l'heure du paiement");
        // Le même élément payé sur un autre poste : refusé, puis rejoué pour de vrai (le refus n'est pas gardé).
        var double_ = Map.of("mode", "ESPECES", "reference", java.util.UUID.randomUUID().toString(), "lignes", List.of(ligne));
        String cleDouble = java.util.UUID.randomUUID().toString();
        for (int i = 0; i < 2; i++) differe(accueil, "/api/caisse/patients/" + patient + "/encaissements", double_, cleDouble, hier.plusSeconds(90))
                .andExpect(status().isConflict()).andExpect(header().doesNotExist("Idempotent-Replay"));

        JsonNode consultation = lire(differe(medecin, "/api/medecin/Consultation/ajouter", Map.of("ticketId", t, "patient", Map.of("id", patient),
                "description", "Aucun", "note", "Fièvre"), java.util.UUID.randomUUID().toString(), hier.plusSeconds(120)).andExpect(status().isCreated()));
        assertEquals(hier.plusSeconds(120), java.time.OffsetDateTime.parse(consultation.get("dateCreation").asText().replaceAll("\\+0000$", "Z")).toInstant());
        differe(medecin, "/api/medecin/prescriptions/complete", Map.of("patientId", patient, "consultationId", consultation.get("id").asInt(), "lignes",
                List.of(Map.of("nomMedicament", "Paracétamol", "dosage", "1 comprimé", "frequence", "3 fois par jour", "duree", "3 jours"))),
                java.util.UUID.randomUUID().toString(), hier.plusSeconds(180)).andExpect(status().isOk());
    }

    /** Courant coupé au serveur juste quand la saisie vient d'être faite : rien n'est gardé à moitié, et le renvoi du poste ne la fait qu'une fois. */
    @Test
    void laSaisieEtSaPreuveSontGardeesEnsemble() throws Exception {
        String accueil = compte("RECEPTIONNISTE", "preuve-accueil"), cle = java.util.UUID.randomUUID().toString(), chemin = "/api/receptionniste/ticket/rapide";
        Map<String, Object> ticket = Map.of("nomComplet", "Sira Preuve", "tel", "76000001", "motifConsultationId", motif("Consultation preuve"), "description", "");
        java.time.Instant quand = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        int avant = jdbc.queryForObject("select count(*) from ticket", Integer.class);
        jdbc.execute("alter table requete_idempotente add constraint courant_coupe check (statut < 0) nocheck");
        try {
            differe(accueil, chemin, ticket, cle, quand).andExpect(status().isServiceUnavailable());
        } finally {
            jdbc.execute("alter table requete_idempotente drop constraint courant_coupe");
        }
        assertEquals(avant, jdbc.queryForObject("select count(*) from ticket", Integer.class), "Sans preuve de réception, le ticket n'est pas gardé non plus");

        JsonNode premiere = lire(differe(accueil, chemin, ticket, cle, quand).andExpect(status().isCreated()).andExpect(header().doesNotExist("Idempotent-Replay")));
        JsonNode renvoi = lire(differe(accueil, chemin, ticket, cle, quand).andExpect(status().isCreated()).andExpect(header().string("Idempotent-Replay", "true")));
        assertEquals(premiere, renvoi, "Le poste reçoit la même réponse, numéros compris");
        assertEquals(avant + 1, jdbc.queryForObject("select count(*) from ticket", Integer.class));
        jdbc.update("update ticket set etat = 'Traiter' where id = ?", premiere.get("id").asLong()); // hors de la file des autres essais
    }

    // ---------------------------------------------------------------- outils

    /** Envoi d'une saisie gardée pendant une coupure : sa clé et son heure réelle l'accompagnent. */
    private ResultActions differe(String jeton, String chemin, Object corps, String cle, java.time.Instant quand) throws Exception {
        return appel(jeton, post(chemin).header("Idempotency-Key", cle).header("X-Saisi-Le", quand.toString()), corps);
    }

    private static Map<String, Object> rdv(long medecin, long patient, String heure, boolean hors) {
        return Map.of("medecinId", medecin, "patientId", patient, "jour", DEMAIN, "debut", heure, "duree", 30, "motif", "Contrôle", "horsPlanning", hors);
    }

    private void pdf(String jeton, String chemin) throws Exception {
        byte[] contenu = appel(jeton, get(chemin), null).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertEquals("%PDF", new String(contenu, 0, 4));
    }

    private ResultActions appel(String jeton, MockHttpServletRequestBuilder requete, Object corps) throws Exception {
        requete.header(HttpHeaders.AUTHORIZATION, jeton);
        if (corps != null) requete.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(corps));
        return mvc.perform(requete);
    }

    private JsonNode lire(ResultActions resultat) throws Exception {
        return json.readTree(resultat.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }

    private long id(String identifiant) { return utilisateurs.findByEmail(identifiant + "@example.test").orElseThrow().getId(); }

    private int motif(String nom) {
        MotifConsultation m = new MotifConsultation();
        m.setNom(nom);
        m.setPrix(2000);
        return motifs.save(m).getId();
    }

    private int analyse(String nom, int prix) {
        var type = new Gestion.Clinique.Samake.Model.TypeAnalyse();
        type.setNom(nom);
        type.setPrix(prix);
        return typesAnalyse.save(type).getId();
    }

    private long patient(String prenom) throws Exception {
        String admin = login("admin-amelioration@example.test", "test-admin-password");
        var fiche = multipart("/api/medecin/patients/ajouter");
        fiche.param("nom", "Diarra").param("prenom", prenom).param("username", prenom + "-amelioration").param("motDePasse", "motdepasse-test")
                .param("phone", "76" + (100000 + Math.abs(prenom.hashCode() % 899999))).param("email", prenom.toLowerCase() + "-patient@example.test")
                .param("sexe", "Femme").param("adresse", "Bamako").param("age", "30").param("poids", "").param("ethenie", "");
        return lire(mvc.perform(fiche.header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isCreated())).get("id").asLong();
    }

    private String compte(String role, String identifiant) throws Exception {
        Utilisateur u = new Utilisateur();
        u.setNom(Character.toUpperCase(identifiant.charAt(0)) + identifiant.substring(1));
        u.setPrenom("Prénom");
        u.setEmail(identifiant + "@example.test");
        u.setPassword(motsDePasse.encode("mdp-" + identifiant));
        u.setRoleType(roles.findByNom(role).orElseThrow());
        utilisateurs.save(u);
        return login(identifiant + "@example.test", "mdp-" + identifiant);
    }

    private String login(String email, String motDePasse) throws Exception {
        return "Bearer " + json.readTree(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", motDePasse)))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("token").asText();
    }
}
