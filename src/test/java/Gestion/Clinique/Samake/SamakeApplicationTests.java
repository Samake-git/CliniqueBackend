package Gestion.Clinique.Samake;

import Gestion.Clinique.Samake.Model.Departement;
import Gestion.Clinique.Samake.Model.MotifConsultation;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Model.TypeAnalyse;
import Gestion.Clinique.Samake.Repository.DepartementRepository;
import Gestion.Clinique.Samake.Repository.MotifConsultationRepository;
import Gestion.Clinique.Samake.Repository.PatientRepository;
import Gestion.Clinique.Samake.Repository.TypeAnalyseRepository;
import Gestion.Clinique.Samake.Repository.ResultatExamenRepository;
import Gestion.Clinique.Samake.Repository.RoleRepository;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import Gestion.Clinique.Samake.Service.ImportReferencesLaboratoire;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:keneyaso-smoke;MODE=MySQL",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "keneyaso.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "keneyaso.admin.email=admin@example.test",
        "keneyaso.admin.password=test-admin-password",
        "keneyaso.mail.enabled=false"
})
@AutoConfigureMockMvc
@org.springframework.test.context.TestExecutionListeners(org.springframework.test.context.support.DependencyInjectionTestExecutionListener.class)
class SamakeApplicationTests {

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private RoleRepository roles;
    @Autowired private Gestion.Clinique.Samake.Repository.UtilisateurRepository utilisateursLabo;
    @Autowired private DepartementRepository departements;
    @Autowired private PatientRepository patients;
    @Autowired private MotifConsultationRepository motifs;
    @Autowired private TypeAnalyseRepository typesAnalyses;
    @Autowired private ResultatExamenRepository resultatsExamen;
    @Autowired private PasswordEncoder motsDePasse;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Test
    void creerUnPatientSansPhotoDepuisLeFormulaire() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        mvc.perform(multipart("/api/medecin/patients/ajouter")
                .param("nom", "Traoré").param("prenom", "Fanta")
                .param("username", "fanta-sans-photo").param("motDePasse", "motdepasse-test")
                .param("phone", "70002233").param("email", "fanta-sans-photo@example.test")
                .param("sexe", "Femme").param("adresse", "Bamako")
                .param("age", "32").param("poids", "").param("ethenie", "")
                .header(HttpHeaders.AUTHORIZATION, admin))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.nom").value("Traoré"));
    }

    @Test
    void ticketEtTriageSaisisPendantUneCoupureGardentLeurHeureEtNePartentQuUneFois() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        long patient = json.readTree(mvc.perform(multipart("/api/medecin/patients/ajouter")
                .param("nom", "Dembele").param("prenom", "Sali").param("phone", "65443322").param("sexe", "Femme").param("age", "30").param("adresse", "Bamako")
                .header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
        MotifConsultation motif = new MotifConsultation();
        motif.setNom("Consultation coupure");
        motif.setPrix(1500);
        motif = motifs.save(motif);
        java.time.Instant saisiLe = java.time.Instant.now().minus(java.time.Duration.ofHours(3)).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        String cle = java.util.UUID.randomUUID().toString();
        var corps = Map.of("description", "Fièvre", "tel", "65443322", "motifConsultation", Map.of("id", motif.getId()),
                "patientId", patient, "etat", "En attente");
        String premier = mvc.perform(post("/api/receptionniste/ticket/Creer").header(HttpHeaders.AUTHORIZATION, admin)
                        .header("Idempotency-Key", cle).header("X-Saisi-Le", saisiLe.toString())
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(corps)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        long ticket = json.readTree(premier).get("id").asLong();
        // Le réseau est retombé pendant la réponse : le même envoi revient, aucun second ticket.
        mvc.perform(post("/api/receptionniste/ticket/Creer").header(HttpHeaders.AUTHORIZATION, admin)
                        .header("Idempotency-Key", cle).header("X-Saisi-Le", saisiLe.toString())
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(corps)))
                .andExpect(status().isCreated()).andExpect(header().string("Idempotent-Replay", "true"))
                .andExpect(jsonPath("$.id").value(ticket));
        org.junit.jupiter.api.Assertions.assertEquals(1L, jdbc.queryForObject("select count(*) from ticket where patient_id = ?", Long.class, patient));
        java.sql.Timestamp cree = jdbc.queryForObject("select date_creation from ticket where id = ?", java.sql.Timestamp.class, ticket);
        org.junit.jupiter.api.Assertions.assertTrue(Math.abs(cree.toInstant().getEpochSecond() - saisiLe.getEpochSecond()) < 2, cree + " / " + saisiLe);

        mvc.perform(post("/api/triage/tickets/" + ticket).header(HttpHeaders.AUTHORIZATION, admin)
                        .header("Idempotency-Key", java.util.UUID.randomUUID().toString()).header("X-Saisi-Le", saisiLe.plusSeconds(600).toString())
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("priorite", "ROUTINE", "temperature", 38.2))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.dateSaisie").value(saisiLe.plusSeconds(600).toString()));

        // Répertoire de l'accueil pour les coupures : identité seulement.
        mvc.perform(get("/api/receptionniste/ticket/patients/repertoire").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$[?(@.id == " + patient + ")].phone").value("65443322"));
        String labo = compteRole("coupure-labo", "LABORANTIN");
        mvc.perform(get("/api/receptionniste/ticket/patients/repertoire").header(HttpHeaders.AUTHORIZATION, labo)).andExpect(status().isForbidden());
    }

    @Test
    void unDoublonEstSignaleALaCreationPuisLesDeuxFichesSontFusionnees() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        long garder = json.readTree(mvc.perform(multipart("/api/medecin/patients/ajouter")
                .param("nom", "Keita").param("prenom", "Oumou").param("phone", "+223 66 77 88 99")
                .param("sexe", "Femme").param("adresse", "").param("dateNaissance", "1988-04-02")
                .header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
        // Même nom et même téléphone (écrit autrement) : l'accueil est prévenu.
        mvc.perform(multipart("/api/medecin/patients/ajouter")
                .param("nom", "KEITA ").param("prenom", "oumou").param("phone", "66778899")
                .param("sexe", "Femme").param("adresse", "Sikasso").param("age", "38")
                .header(HttpHeaders.AUTHORIZATION, admin))
            .andExpect(status().isConflict()).andExpect(content().string(org.hamcrest.Matchers.startsWith("DOUBLON|")));
        // Créée quand même (fiche en double) ; on lui rattache un ticket.
        long doublon = json.readTree(mvc.perform(multipart("/api/medecin/patients/ajouter")
                .param("nom", "KEITA ").param("prenom", "oumou").param("phone", "66778899")
                .param("sexe", "Femme").param("adresse", "Sikasso").param("age", "38").param("confirmerDoublon", "true")
                .header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
        MotifConsultation motif = new MotifConsultation();
        motif.setNom("Consultation fusion");
        motif.setPrix(2000);
        motif = motifs.save(motif);
        envoyer(admin, "/api/receptionniste/ticket/Creer", Map.of("description", "Toux", "tel", "66778899",
                "motifConsultation", Map.of("id", motif.getId()), "patientId", doublon, "etat", "En attente"), 201);

        String chemin = "/api/medecin/patients/" + doublon + "/fusion-vers/" + garder;
        mvc.perform(get(chemin).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.aDeplacer[?(@.libelle == 'Tickets')].nombre").value(1))
                .andExpect(jsonPath("$.completes[0]").value("adresse"));
        mvc.perform(delete(chemin).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isBadRequest());
        mvc.perform(delete("/api/medecin/patients/" + garder + "/fusion-vers/" + garder).param("motif", "x")
                .header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isBadRequest());
        // Un compte sans droit de suppression des patients ne peut pas fusionner.
        String accueil = compteRole("fusion-accueil", "RECEPTIONNISTE");
        mvc.perform(delete(chemin).param("motif", "Doublon").header(HttpHeaders.AUTHORIZATION, accueil)).andExpect(status().isForbidden());

        mvc.perform(delete(chemin).param("motif", "Inscrite deux fois à l'accueil").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.elementsDeplaces").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.patient.adresse").value("Sikasso"));
        org.junit.jupiter.api.Assertions.assertTrue(patients.findById(doublon).isEmpty());
        mvc.perform(get("/api/receptionniste/ticket/page").param("q", "Toux").param("page", "0").param("taille", "50")
                .header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk());
        org.junit.jupiter.api.Assertions.assertEquals(1L, ((Number) jdbc.queryForObject(
                "select count(*) from ticket where patient_id = ?", Long.class, garder)).longValue());
        mvc.perform(get("/api/journal").param("page", "0").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("FUSION")));
    }

    @Test
    void patientSansEmailRecoitUnAccesParTelephoneAChangerALaPremiereConnexion() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        String cree = mvc.perform(multipart("/api/medecin/patients/ajouter")
                .param("nom", "Coulibaly").param("prenom", "Kadiatou")
                .param("phone", "+223 76 55 44 33").param("email", "")
                .param("sexe", "Femme").param("adresse", "Bamako").param("age", "25")
                .header(HttpHeaders.AUTHORIZATION, admin))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.accesPortail.identifiant").value("76554433"))
            .andReturn().getResponse().getContentAsString();
        String provisoire = json.readTree(cree).at("/accesPortail/motDePasse").asText();
        long id = json.readTree(cree).get("id").asLong();
        // Connexion avec le téléphone tel qu'on le tape, mot de passe provisoire : tout est fermé sauf le changement.
        String reponse = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "76 55 44 33", "password", provisoire))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.changementMotDePasse").value(true))
                .andReturn().getResponse().getContentAsString();
        String portail = "Bearer " + json.readTree(reponse).get("token").asText();
        mvc.perform(get("/api/patient/consultations/afficher").header(HttpHeaders.AUTHORIZATION, portail))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("MOT_DE_PASSE_PROVISOIRE"));
        mvc.perform(put("/api/auth/mot-de-passe").header(HttpHeaders.AUTHORIZATION, portail)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("ancienMotDePasse", provisoire, "nouveauMotDePasse", provisoire))))
                .andExpect(status().isBadRequest());
        String nouveauJeton = mvc.perform(put("/api/auth/mot-de-passe").header(HttpHeaders.AUTHORIZATION, portail)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("ancienMotDePasse", provisoire, "nouveauMotDePasse", "mon-secret-2026"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        mvc.perform(get("/api/patient/consultations/afficher").header(HttpHeaders.AUTHORIZATION, portail))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/patient/consultations/afficher").header(HttpHeaders.AUTHORIZATION,
                        "Bearer " + json.readTree(nouveauJeton).get("token").asText()))
                .andExpect(status().isOk());
        // Mot de passe oublié : l'accueil en redonne un provisoire, l'identifiant ne change pas.
        mvc.perform(post("/api/medecin/patients/" + id + "/acces-portail").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.identifiant").value("76554433"));
        // Une sœur qui partage le même téléphone reçoit un identifiant distinct.
        mvc.perform(multipart("/api/medecin/patients/ajouter")
                .param("nom", "Coulibaly").param("prenom", "Awa").param("phone", "76554433")
                .param("sexe", "Femme").param("adresse", "Bamako").param("age", "8")
                .header(HttpHeaders.AUTHORIZATION, admin))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.accesPortail.identifiant").value("76554433-2"));
    }

    @Test
    void leMedecinNeVoitAuLaboratoireQueSesPropresDemandes() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        String drA = medecinLabo("labo-dra"), drB = medecinLabo("labo-drb");
        Patient patient = new Patient();
        patient.setNom("Sangare");
        patient.setPrenom("Fanta");
        patient.setPhone("70009922");
        patient.setRoleType(roles.findByNom("PATIENT").orElseThrow());
        patient.setEmail("fanta-labo@example.test");
        patient.setPassword(motsDePasse.encode("fanta-labo-test"));
        patient = patients.save(patient);
        MotifConsultation motif = new MotifConsultation();
        motif.setNom("Consultation (labo médecin)");
        motif.setPrix(0);
        motif = motifs.save(motif);
        TypeAnalyse type = new TypeAnalyse();
        type.setNom("NFS (labo médecin)");
        type.setPrix(0);
        type = typesAnalyses.save(type);
        long ticketId = json.readTree(envoyer(admin, "/api/receptionniste/ticket/Creer", Map.of("description", "Fièvre",
                "tel", patient.getPhone(), "motifConsultation", Map.of("id", motif.getId()), "patientId", patient.getId()), 201)).get("id").asLong();
        int consultation = json.readTree(envoyer(drA, "/api/medecin/Consultation/ajouter", Map.of("ticketId", ticketId,
                "description", "Fièvre", "note", "Bilan"), 201)).get("id").asInt();
        // Aucune analyse encore : « aucune analyse demandée », et non « demandées par un autre médecin ».
        mvc.perform(get("/api/laboratoire/comptes-rendus/" + consultation).header(HttpHeaders.AUTHORIZATION, drA)).andExpect(status().isNotFound());
        int deA = json.readTree(envoyer(drA, "/api/laboratoire/demandes", Map.of("consultationId", consultation, "typeId", type.getId()), 201)).get("id").asInt();
        int deAdmin = json.readTree(envoyer(admin, "/api/laboratoire/demandes", Map.of("consultationId", consultation, "typeId", type.getId()), 201)).get("id").asInt();

        mvc.perform(get("/api/laboratoire/demandes").header(HttpHeaders.AUTHORIZATION, drA)).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(deA))).andExpect(jsonPath("$[*].id", not(hasItem(deAdmin))));
        mvc.perform(get("/api/laboratoire/demandes").header(HttpHeaders.AUTHORIZATION, drB)).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", not(hasItem(deA))));
        mvc.perform(get("/api/laboratoire/demandes/" + deA).header(HttpHeaders.AUTHORIZATION, drA)).andExpect(status().isOk());
        mvc.perform(get("/api/laboratoire/demandes/" + deA).header(HttpHeaders.AUTHORIZATION, drB)).andExpect(status().isForbidden());
        mvc.perform(get("/api/medecin/analyses/afficher/" + deA).header(HttpHeaders.AUTHORIZATION, drA)).andExpect(status().isOk());
        mvc.perform(get("/api/medecin/analyses/afficher/" + deAdmin).header(HttpHeaders.AUTHORIZATION, drA)).andExpect(status().isNotFound());
        // L'ancien registre n'est plus une porte d'entrée pour le médecin : il demande depuis la consultation.
        envoyer(drA, "/api/medecin/analyses/ajouter",
                Map.of("patient", Map.of("id", patient.getId()), "typeAnalyse", Map.of("id", type.getId())), 403);
        int ancienAdmin = json.readTree(envoyer(admin, "/api/medecin/analyses/ajouter",
                Map.of("patient", Map.of("id", patient.getId()), "typeAnalyse", Map.of("id", type.getId())), 200)).get("id").asInt();
        mvc.perform(get("/api/medecin/analyses/page").header(HttpHeaders.AUTHORIZATION, drA)).andExpect(status().isOk())
                .andExpect(jsonPath("$.contenu[*].id", not(hasItem(ancienAdmin))));
        mvc.perform(get("/api/medecin/analyses/afficherTous").header(HttpHeaders.AUTHORIZATION, drA)).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", not(hasItem(ancienAdmin))));
        // Le laboratoire et l'administration voient toutes les demandes.
        mvc.perform(get("/api/laboratoire/demandes").header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItems(deA, deAdmin)));
        // Les anciennes routes et les postes du laboratoire suivent la même règle.
        mvc.perform(get("/api/laboratoire/comptes-rendus/" + consultation).header(HttpHeaders.AUTHORIZATION, drA)).andExpect(status().isOk());
        mvc.perform(get("/api/laboratoire/comptes-rendus/" + consultation).header(HttpHeaders.AUTHORIZATION, drB)).andExpect(status().isForbidden());
        // Le médecin imprime le compte rendu de sa consultation (tracé), pas celui d'un autre, ni en série.
        mvc.perform(post("/api/laboratoire/comptes-rendus/impressions").header(HttpHeaders.AUTHORIZATION, drA)
                .contentType(MediaType.APPLICATION_JSON).content("{\"consultationIds\":[" + consultation + "]}")).andExpect(status().isNoContent());
        mvc.perform(post("/api/laboratoire/comptes-rendus/impressions").header(HttpHeaders.AUTHORIZATION, drB)
                .contentType(MediaType.APPLICATION_JSON).content("{\"consultationIds\":[" + consultation + "]}")).andExpect(status().isForbidden());
        mvc.perform(get("/api/laboratoire/etiquettes").param("ids", String.valueOf(deA)).header(HttpHeaders.AUTHORIZATION, drA))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/laborantin/type-analyses/ajouter").header(HttpHeaders.AUTHORIZATION, drA)
                .contentType(MediaType.APPLICATION_JSON).content("{\"nom\":\"Interdit\",\"prix\":0}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/laborantin/resultats-examens/ajouter").header(HttpHeaders.AUTHORIZATION, drA)
                .contentType(MediaType.APPLICATION_JSON).content("{\"nomExamen\":\"Interdit\"}")).andExpect(status().isForbidden());
        mvc.perform(get("/api/laborantin/resultats-examens/page").header(HttpHeaders.AUTHORIZATION, drA)).andExpect(status().isForbidden());
        mvc.perform(post("/api/laboratoire/categories/usuelles").header(HttpHeaders.AUTHORIZATION, drA)).andExpect(status().isForbidden());
        // Le médecin demande l'analyse mais ne saisit pas le résultat, et ne le voit pas avant validation et paiement.
        String fiche = "/api/laboratoire/demandes/" + deA;
        mvc.perform(post(fiche + "/saisir").header(HttpHeaders.AUTHORIZATION, drA)
                .contentType(MediaType.APPLICATION_JSON).content("{\"texte\":\"Valeur\"}")).andExpect(status().isForbidden());
        mvc.perform(get(fiche + "/contexte").header(HttpHeaders.AUTHORIZATION, drA)).andExpect(status().isForbidden());
        envoyerPut(admin, fiche + "/priorite", Map.of("priorite", "URGENT"));
        mvc.perform(post(fiche + "/prelever").header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"M-1\",\"nature\":\"Sang\"}")).andExpect(status().isOk());
        mvc.perform(post(fiche + "/reception").header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"accepte\":true}")).andExpect(status().isOk());
        mvc.perform(post(fiche + "/saisir").header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"texte\":\"Valeur confidentielle\"}")).andExpect(status().isOk());
        mvc.perform(get(fiche).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.resultat").value("Valeur confidentielle"));
        mvc.perform(get(fiche).header(HttpHeaders.AUTHORIZATION, drA)).andExpect(status().isOk())
                .andExpect(jsonPath("$.resultat").doesNotExist()).andExpect(jsonPath("$.mesures").isEmpty());
        mvc.perform(get("/api/laboratoire/demandes").header(HttpHeaders.AUTHORIZATION, drA)).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + deA + ")].resultat").value(org.hamcrest.Matchers.everyItem(org.hamcrest.Matchers.nullValue())));
        // Le médecin ne crée pas de motif de consultation, sauf si la direction le lui accorde.
        mvc.perform(post("/api/medecin/motifconsultation/Creer").header(HttpHeaders.AUTHORIZATION, drA)
                .contentType(MediaType.APPLICATION_JSON).content("{\"nom\":\"Interdit\",\"prix\":1000}")).andExpect(status().isForbidden());
        mvc.perform(put("/api/medecin/motifconsultation/modifier/" + motif.getId()).header(HttpHeaders.AUTHORIZATION, drA)
                .contentType(MediaType.APPLICATION_JSON).content("{\"nom\":\"Interdit\",\"prix\":1000}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/medecin/motifconsultation/Creer").header(HttpHeaders.AUTHORIZATION, admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"nom\":\"Motif direction\",\"prix\":1000}")).andExpect(status().isCreated());
        // Et la maternité n'est plus dans les droits du médecin.
        mvc.perform(get("/api/maternite/tableau").header(HttpHeaders.AUTHORIZATION, drA)).andExpect(status().isForbidden());
    }

    @Test
    void unTicketNeSuitQuUnMedecinDeLaPriseEnChargeAuTraitement() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        String drA = medecinLabo("ticket-dra"), drB = medecinLabo("ticket-drb");
        String accueil = compteRole("ticket-accueil", "RECEPTIONNISTE");
        Patient patient = new Patient();
        patient.setNom("Coulibaly");
        patient.setPrenom("Adama");
        patient.setPhone("70008811");
        patient.setRoleType(roles.findByNom("PATIENT").orElseThrow());
        patient.setEmail("adama-ticket@example.test");
        patient.setPassword(motsDePasse.encode("adama-ticket-test"));
        patient = patients.save(patient);
        MotifConsultation motif = new MotifConsultation();
        motif.setNom("Consultation (prise en charge)");
        motif.setPrix(0);
        motif = motifs.save(motif);
        long ticket = json.readTree(envoyer(admin, "/api/receptionniste/ticket/Creer", Map.of("description", "Toux",
                "tel", patient.getPhone(), "motifConsultation", Map.of("id", motif.getId()), "patientId", patient.getId()), 201)).get("id").asLong();
        String prendre = "/api/medecin/ticket/prise-en-charge/" + ticket, rendre = "/api/medecin/ticket/liberer/" + ticket,
                traiter = "/api/medecin/ticket/traiter/" + ticket;

        // L'accueil ne prend pas un ticket en charge.
        mvc.perform(put(prendre).header(HttpHeaders.AUTHORIZATION, accueil)).andExpect(status().isForbidden());
        // Le Dr A le prend : l'état change et le ticket est à lui.
        mvc.perform(put(prendre).header(HttpHeaders.AUTHORIZATION, drA)).andExpect(status().isOk())
                .andExpect(jsonPath("$.etatLibelle").value("Pris en charge")).andExpect(jsonPath("$.prisParMoi").value(true))
                .andExpect(jsonPath("$.priseEnCharge.medecin").value("ticket-dra MEDECIN"));
        mvc.perform(put(prendre).header(HttpHeaders.AUTHORIZATION, drA)).andExpect(status().isOk());
        // Le Dr B ne peut ni le prendre, ni le consulter, ni le rendre, ni le clore.
        mvc.perform(put(prendre).header(HttpHeaders.AUTHORIZATION, drB)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("déjà pris en charge par Dr ticket-dra")));
        envoyer(drB, "/api/medecin/Consultation/ajouter", Map.of("ticketId", ticket, "description", "Toux", "note", ""), 409);
        mvc.perform(put(rendre).header(HttpHeaders.AUTHORIZATION, drB)).andExpect(status().isConflict());
        mvc.perform(put(traiter).header(HttpHeaders.AUTHORIZATION, drA)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Démarrez d'abord la consultation")));
        mvc.perform(get("/api/receptionniste/ticket/afficher/" + ticket).header(HttpHeaders.AUTHORIZATION, drB)).andExpect(status().isOk())
                .andExpect(jsonPath("$.prisParMoi").value(false)).andExpect(jsonPath("$.medecin").doesNotExist());
        // Le Dr A le rend à la file : le Dr B peut alors le prendre et le consulter.
        mvc.perform(put(rendre).header(HttpHeaders.AUTHORIZATION, drA)).andExpect(status().isOk())
                .andExpect(jsonPath("$.etatLibelle").value("En attente")).andExpect(jsonPath("$.priseEnCharge").doesNotExist());
        mvc.perform(put(prendre).header(HttpHeaders.AUTHORIZATION, drB)).andExpect(status().isOk());
        envoyer(drB, "/api/medecin/Consultation/ajouter", Map.of("ticketId", ticket, "description", "Toux", "note", ""), 201);
        mvc.perform(get("/api/receptionniste/ticket/afficher/" + ticket).header(HttpHeaders.AUTHORIZATION, drB)).andExpect(status().isOk())
                .andExpect(jsonPath("$.etatLibelle").value("En consultation"));
        mvc.perform(put(rendre).header(HttpHeaders.AUTHORIZATION, drB)).andExpect(status().isConflict());
        mvc.perform(put(traiter).header(HttpHeaders.AUTHORIZATION, drA)).andExpect(status().isConflict());
        mvc.perform(put(traiter).header(HttpHeaders.AUTHORIZATION, drB)).andExpect(status().isOk())
                .andExpect(jsonPath("$.etatLibelle").value("Traité"));
        mvc.perform(put(prendre).header(HttpHeaders.AUTHORIZATION, drA)).andExpect(status().isConflict());
    }

    /** La publication des résultats exige un laborantin habilité : l'administration ne valide pas à sa place. */
    private String biologiste() throws Exception {
        String email = "biologiste-tests@example.test";
        if (utilisateursLabo.findByEmail(email).isEmpty()) {
            Utilisateur b = new Utilisateur();
            b.setNom("Biologiste");
            b.setPrenom("Tests");
            b.setEmail(email);
            b.setPassword(motsDePasse.encode("mdp-biologiste-tests"));
            b.setRoleType(roles.findByNom("LABORANTIN").orElseThrow());
            utilisateursLabo.save(b);
        }
        return login(email, "mdp-biologiste-tests");
    }

    private String medecinLabo(String identifiant) throws Exception {
        return compteRole(identifiant, "MEDECIN");
    }

    private String compteRole(String identifiant, String role) throws Exception {
        Utilisateur m = new Utilisateur();
        m.setNom(role);
        m.setPrenom(identifiant);
        m.setEmail(identifiant + "@example.test");
        m.setPassword(motsDePasse.encode("mdp-" + identifiant));
        m.setRoleType(roles.findByNom(role).orElseThrow());
        utilisateursLabo.save(m);
        return login(identifiant + "@example.test", "mdp-" + identifiant);
    }

    @Test
    void analysePrescriteApresLePaiementDeLaConsultationRouvreLaFacture() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        Patient patient = new Patient();
        patient.setNom("Diarra");
        patient.setPrenom("Oumou");
        patient.setPhone("70009911");
        patient.setRoleType(roles.findByNom("PATIENT").orElseThrow());
        patient.setEmail("oumou-caisse@example.test");
        patient.setPassword(motsDePasse.encode("oumou-caisse-test"));
        patient = patients.save(patient);
        MotifConsultation motif = new MotifConsultation();
        motif.setNom("Consultation (caisse)");
        motif.setPrix(2000);
        motif = motifs.save(motif);
        TypeAnalyse type = new TypeAnalyse();
        type.setNom("Goutte épaisse (caisse)");
        type.setPrix(1500);
        type = typesAnalyses.save(type);
        long ticketId = json.readTree(envoyer(admin, "/api/receptionniste/ticket/Creer", Map.of("description", "Fièvre",
                "tel", patient.getPhone(), "motifConsultation", Map.of("id", motif.getId()), "patientId", patient.getId()), 201)).get("id").asLong();
        int consultation = json.readTree(envoyer(admin, "/api/medecin/Consultation/ajouter", Map.of("ticketId", ticketId,
                "description", "Fièvre", "note", "Paludisme ?"), 201)).get("id").asInt();
        String facture = "/api/caisse/tickets/" + ticketId + "/facture";
        envoyer(admin, facture, Map.of(), 200);
        envoyer(admin, facture + "/paiements", Map.of("montant", 2000, "mode", "ESPECES",
                "reference", java.util.UUID.randomUUID().toString()), 200);
        // Le médecin prescrit après le paiement : l'analyse entre d'office dans la facture, la visite n'est plus soldée.
        envoyer(admin, "/api/laboratoire/demandes", Map.of("consultationId", consultation, "typeId", type.getId()), 201);
        mvc.perform(get("/api/caisse/tickets/" + ticketId).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.facture.reste").value(1500))
                .andExpect(jsonPath("$.visite.dejaEncaisse").value(false));
    }

    @Test
    void reprendreLeTicketEnConsultationSansRessaisie() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        Patient patient = new Patient();
        patient.setNom("Konaté");
        patient.setPrenom("Awa");
        patient.setPhone("70001122");
        patient.setRoleType(roles.findByNom("PATIENT").orElseThrow());
        patient.setEmail("patient-parcours@example.test");
        patient.setPassword(motsDePasse.encode("test-patient-parcours"));
        patient = patients.save(patient);
        String portail = login(patient.getEmail(), "test-patient-parcours");
        MotifConsultation motif = new MotifConsultation();
        motif.setNom("Consultation générale");
        motif.setPrix(3000);
        motif = motifs.save(motif);

        mvc.perform(get("/api/receptionniste/ticket/patients").param("recherche", "001122")
                        .header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(patient.getId().intValue()))
                .andExpect(jsonPath("$[0].email").doesNotExist());
        String creation = json.writeValueAsString(Map.of("description", "Accueil", "tel", patient.getPhone(),
                "motifConsultation", Map.of("id", motif.getId()), "patientId", patient.getId()));
        String ticket = mvc.perform(post("/api/receptionniste/ticket/Creer").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(creation))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.patientAccueil.id").value(patient.getId().intValue()))
                .andReturn().getResponse().getContentAsString();
        long ticketId = json.readTree(ticket).get("id").asLong();
        String triagePath = "/api/triage/tickets/" + ticketId;
        mvc.perform(get(triagePath).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revisions").isEmpty());
        mvc.perform(post(triagePath).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"priorite\":\"ROUTINE\",\"systolique\":120}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(triagePath).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"priorite\":\"ROUTINE\",\"temperature\":37.1,\"soins\":\"Observation\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.revision").value(1));
        String correction = "{\"revision\":1,\"priorite\":\"PRIORITAIRE\",\"motifCorrection\":\"Vérification\"}";
        mvc.perform(put(triagePath).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(correction))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(2));
        mvc.perform(put(triagePath).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(correction))
                .andExpect(status().isConflict());
        String consultation = json.writeValueAsString(Map.of("ticketId", ticketId, "description", "Visite", "note", "Suivi"));
        mvc.perform(post("/api/medecin/Consultation/ajouter").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("ticketId", ticketId, "patient", Map.of("id", patient.getId() + 1)))))
                .andExpect(status().isConflict());
        // Le médecin choisit seulement le patient : la consultation se rattache d'elle-même à sa visite ouverte du jour.
        String creee = mvc.perform(post("/api/medecin/Consultation/ajouter").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                                "patient", Map.of("id", patient.getId()), "description", "Visite", "note", "Suivi"))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.patient.id").value(patient.getId().intValue()))
                .andExpect(jsonPath("$.ticketId").value((int) ticketId))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(post("/api/medecin/Consultation/ajouter").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(consultation))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/receptionniste/ticket/afficher/{id}", ticketId).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.etat").value("En consultation"));
        mvc.perform(get(triagePath).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cloture").value(true))
                .andExpect(jsonPath("$.revisions[0].priorite").value("PRIORITAIRE"))
                .andExpect(jsonPath("$.revisions[1].temperature").value(37.1));
        mvc.perform(put(triagePath).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(correction.replace("\"revision\":1", "\"revision\":2")))
                .andExpect(status().isConflict());

        String caissePath = "/api/caisse/tickets/" + ticketId;
        String facturePath = caissePath + "/facture";
        mvc.perform(get("/api/caisse/tickets").param("recherche", Long.toString(ticketId)).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].ticketId").value((int) ticketId))
                .andExpect(jsonPath("$[0].phone").doesNotExist());
        mvc.perform(post(facturePath).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(3000));
        mvc.perform(post(facturePath + "/lignes").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"libelle\":\"Acte fictif\",\"quantite\":2,\"prixUnitaire\":500}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(4000));
        String paiement = "{\"montant\":1500,\"mode\":\"ESPECES\",\"reference\":\"30e798cc-e2f0-4f4a-a5d2-fe77eb3734ee\"}";
        mvc.perform(post(facturePath + "/paiements").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(paiement.replace("1500", "1500.50")))
                .andExpect(status().isBadRequest());
        String paye = mvc.perform(post(facturePath + "/paiements").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(paiement))
                .andExpect(status().isOk()).andExpect(jsonPath("$.reste").value(2500))
                .andReturn().getResponse().getContentAsString();
        String graphiqueCaisse = "/api/tableau-de-bord/caisse";
        mvc.perform(get(graphiqueCaisse).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(14))
                .andExpect(jsonPath("$[13].montant").value(1500.0));
        mvc.perform(get(graphiqueCaisse + "/total").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$").value(1500.0));
        long reglementId = json.readTree(paye).get("paiements").get(0).get("id").asLong();
        mvc.perform(post(facturePath + "/paiements").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(paiement))
                .andExpect(status().isOk()).andExpect(jsonPath("$.paiements.length()").value(1));
        // L'ancien encaissement direct n'existe plus : tout passe par la facture.
        mvc.perform(post("/api/receptionniste/ticket/payer/{id}", ticketId).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().is4xxClientError());
        mvc.perform(post(facturePath + "/paiements").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paiement.replace("1500", "3000").replace("fe77eb3734ee", "fe77eb3734ef")))
                .andExpect(status().isConflict());
        mvc.perform(post(facturePath + "/paiements/" + reglementId + "/annuler").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"Erreur de saisie\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.reste").value(4000))
                .andExpect(jsonPath("$.paiements[0].motifAnnulation").value("Erreur de saisie"));
        mvc.perform(get(graphiqueCaisse).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[13].montant").value(0.0));
        mvc.perform(get(graphiqueCaisse + "/total").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$").value(0.0));
        String mobile = "{\"montant\":4000,\"mode\":\"MOBILE_MONEY\",\"reference\":\"5b0f7f0e-0d1c-4c55-9a52-0c1d2e3f4a5b\"";
        mvc.perform(post(facturePath + "/paiements").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(mobile + "}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(facturePath + "/paiements").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(mobile + ",\"referenceExterne\":\" OM-77881 \"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.reste").value(0))
                .andExpect(jsonPath("$.paiements[1].referenceExterne").value("OM-77881"));
        mvc.perform(get("/api/caisse/tickets").param("recherche", Long.toString(ticketId)).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].dejaEncaisse").value(true));

        TypeAnalyse type = new TypeAnalyse();
        type.setNom("Hémogramme (démonstration)");
        type.setPrix(1200);
        type = typesAnalyses.save(type);
        String referencesPath = "/api/laboratoire/types/" + type.getId() + "/references";
        String reference = """
                {"parametre":"Hémoglobine","unite":"unité fictive","contexte":"Méthode A","typeReference":"QUANTITATIVE",
                 "borneBasse":"8","borneHaute":"12","critiqueBasse":"5,2","source":"Procédure de test V1"}
                """.strip();
        mvc.perform(get(referencesPath + "/modele").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(header().exists(HttpHeaders.CONTENT_DISPOSITION));
        String ligneCsv = "Hémoglobine;QUANTITATIVE;unité fictive;Méthode A;8;12;5,2;;;;Procédure de test V1";
        mvc.perform(multipart(referencesPath + "/imports").file(csv(ligneCsv.replace(";8;12;", ";12;8;")))
                        .header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value(
                        org.hamcrest.Matchers.startsWith("Ligne 2")));
        mvc.perform(multipart(referencesPath + "/imports").file(csv(ligneCsv + "\r\n" + ligneCsv))
                        .header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isBadRequest());
        String apercu = mvc.perform(multipart(referencesPath + "/imports").file(csv(ligneCsv))
                        .header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].critiqueBasse").value("5.2"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        mvc.perform(get(referencesPath).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mvc.perform(put(referencesPath).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(apercu))
                .andExpect(status().isOk());
        mvc.perform(get(referencesPath).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].contexte").value("Méthode A"));
        int consultationId = json.readTree(creee).get("id").asInt();
        String demandes = "/api/laboratoire/demandes";
        String contenu = mvc.perform(post(demandes).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("consultationId", consultationId, "typeId", type.getId()))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.etape").value("DEMANDEE"))
                .andReturn().getResponse().getContentAsString();
        int analyseId = json.readTree(contenu).get("id").asInt();
        String demande = demandes + "/" + analyseId;
        mvc.perform(post(demande + "/valider").header(HttpHeaders.AUTHORIZATION, biologiste()))
                .andExpect(status().isConflict());
        // Paiement avant prélèvement : une analyse de routine non réglée n'est pas prélevée…
        mvc.perform(post(demande + "/prelever").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"F-0\",\"nature\":\"Spécimen de démonstration\"}"))
                .andExpect(status().isConflict());
        mvc.perform(get(demande).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.regle").value(false));
        // …sauf en urgence : le prélèvement est fait et tracé pour régularisation à la caisse.
        envoyerPut(admin, "/api/laboratoire/demandes/" + analyseId + "/priorite", Map.of("priorite", "URGENT"));
        mvc.perform(post(demande + "/prelever").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"F-1\",\"nature\":\"Spécimen de démonstration\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.etape").value("PRELEVEE"))
                .andExpect(jsonPath("$.journal[?(@.action == 'PRELEVEMENT_AVANT_PAIEMENT')]").isNotEmpty());
        mvc.perform(post(demande + "/reception").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"accepte\":false,\"motif\":\"Étiquette illisible\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.etape").value("DEMANDEE"))
                .andExpect(jsonPath("$.journal[?(@.action == 'REFUS_ECHANTILLON')]").isNotEmpty());
        mvc.perform(post(demande + "/prelever").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"F-2\",\"nature\":\"Spécimen de démonstration\"}"))
                .andExpect(status().isOk());
        mvc.perform(post(demande + "/saisir").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"texte\":\"Valeur\"}"))
                .andExpect(status().isConflict());
        mvc.perform(post(demande + "/reception").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"accepte\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.recuLe").isNotEmpty());
        String mesures = """
                                {"mesures":[
                                  {"reference":%s,"valeur":"5,2","commentaire":"Commentaire fictif"},
                                  {"reference":{"parametre":"Paramètre B","norme":"Attendu fictif"},"valeur":"Valeur libre"}
                                ]}
                                """.formatted(reference);
        mvc.perform(post(demande + "/classer").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(mesures))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].classement").value("CRITIQUE_BAS"));
        mvc.perform(get(demande).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.mesures").isEmpty());
        String saisie = mvc.perform(post(demande + "/saisir").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(mesures))
                .andExpect(status().isOk()).andExpect(jsonPath("$.etape").value("A_VALIDER"))
                .andExpect(jsonPath("$.mesures[0].classement").value("CRITIQUE_BAS"))
                .andExpect(jsonPath("$.mesures[1].classement").value("NON_CLASSE"))
                .andReturn().getResponse().getContentAsString();
        String saisiLe = json.readTree(saisie).get("saisiLe").asText();
        mvc.perform(post(demande + "/retour").header(HttpHeaders.AUTHORIZATION, biologiste())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("saisiLe", saisiLe, "motif", "Vérifier la transcription"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.etape").value("PRELEVEE"));
        String deuxiemeSaisie = mvc.perform(post(demande + "/saisir").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(mesures))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String nouvelleSaisie = json.readTree(deuxiemeSaisie).get("saisiLe").asText();
        mvc.perform(post(demande + "/valider").header(HttpHeaders.AUTHORIZATION, biologiste())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("saisiLe", saisiLe, "communication", "Appel fictif"))))
                .andExpect(status().isConflict());
        mvc.perform(put(referencesPath).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content("[]"))
                .andExpect(status().isOk());
        mvc.perform(get(demande).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.mesures[0].reference.contexte").value("Méthode A"));
        mvc.perform(get("/api/tableau-de-bord/laboratoire").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.A_VALIDER").value(1));
        org.junit.jupiter.api.Assertions.assertEquals(0, resultatsExamen.count());
        mvc.perform(get("/api/patient/Resultat_Analyse/afficher").header(HttpHeaders.AUTHORIZATION, portail))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        // Prescrite alors que la facture de la visite est ouverte, l'analyse y entre d'office (réglable avant le résultat).
        mvc.perform(get(caissePath).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.facture.lignes[?(@.analyseId == " + analyseId + ")]").exists());
        mvc.perform(get(caissePath + "/analyses").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mvc.perform(post(demande + "/valider").header(HttpHeaders.AUTHORIZATION, biologiste())
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("saisiLe", nouvelleSaisie))))
                .andExpect(status().isBadRequest());
        mvc.perform(post(demande + "/valider").header(HttpHeaders.AUTHORIZATION, biologiste())
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(
                                Map.of("saisiLe", nouvelleSaisie, "communication", "Appel fictif au demandeur, contact confirmé"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.etape").value("VALIDEE"))
                .andExpect(jsonPath("$.versionRapport").value(1));
        String suivis = "/api/laboratoire/suivis-critiques";
        String ouvert = mvc.perform(get(suivis).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].revision").value(1))
                .andExpect(jsonPath("$[0].contacts").isEmpty())
                .andReturn().getResponse().getContentAsString();
        String contacts = suivis + "/" + json.readTree(ouvert).get(0).get("id").asLong() + "/contacts";
        String manque = """
                {"reference":"b8913d4d-064a-43a6-8081-42538fd79390","canal":"TELEPHONE",
                 "destinataire":"Demandeur fictif","issue":"SANS_REPONSE"}
                """;
        for (int essai = 0; essai < 2; essai++) {
            mvc.perform(post(contacts).header(HttpHeaders.AUTHORIZATION, admin)
                            .contentType(MediaType.APPLICATION_JSON).content(manque))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.contacts.length()").value(1))
                    .andExpect(jsonPath("$.confirmeLe").isEmpty());
        }
        mvc.perform(get(suivis + "/total").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$").value(1));
        String confirmation = manque.replace("42538fd79390", "42538fd79391").replace("SANS_REPONSE", "RECEPTION_CONFIRMEE");
        mvc.perform(post(contacts).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(confirmation))
                .andExpect(status().isOk()).andExpect(jsonPath("$.contacts.length()").value(2))
                .andExpect(jsonPath("$.confirmeLe").isNotEmpty());
        mvc.perform(get(suivis).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mvc.perform(post(contacts).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(manque.replace("42538fd79390", "42538fd79392")))
                .andExpect(status().isConflict());
        org.junit.jupiter.api.Assertions.assertEquals(2, resultatsExamen.count());
        var resultat = resultatsExamen.findAll().stream()
                .filter(mesure -> mesure.getNomExamen().equals("Hémogramme (démonstration) · Hémoglobine")).findFirst().orElseThrow();
        org.junit.jupiter.api.Assertions.assertEquals("5,2", resultat.getResultat());
        org.junit.jupiter.api.Assertions.assertEquals("unité fictive", resultat.getUnite());
        org.junit.jupiter.api.Assertions.assertEquals("8 à 12", resultat.getNorme());
        org.junit.jupiter.api.Assertions.assertEquals("Méthode A", resultat.getContexteReference());
        org.junit.jupiter.api.Assertions.assertEquals("Commentaire fictif", resultat.getCommentaire());
        mvc.perform(post(demande + "/saisir").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(mesures))
                .andExpect(status().isConflict());
        var rectification = (tools.jackson.databind.node.ObjectNode) json.readTree(mesures.replace("\"valeur\":\"5,2\"", "\"valeur\":\"8\""));
        rectification.put("revision", 1);
        rectification.put("motif", "Rectification fictive");
        mvc.perform(post(demande + "/rectifier").header(HttpHeaders.AUTHORIZATION, biologiste())
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(rectification)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.versionRapport").value(2));
        mvc.perform(get(demande + "/rapports/1").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rapport.mesures[0].valeur").value("5,2"))
                .andExpect(jsonPath("$.rapport.mesures[0].classement").value("CRITIQUE_BAS"))
                .andExpect(jsonPath("$.rapport.codeEchantillon").value("F-2"))
                .andExpect(jsonPath("$.versionActive").value(2));
        mvc.perform(get(demande + "/rapports/2").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rapport.mesures[0].classement").value("DANS_REFERENCE"));
        mvc.perform(get(suivis).param("historique", "true").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].versionActive").value(false))
                .andExpect(jsonPath("$[0].contacts.length()").value(2));
        var publies = resultatsExamen.trouverResultatsPourPatient(patient.getId());
        org.junit.jupiter.api.Assertions.assertEquals(2, publies.size());
        org.junit.jupiter.api.Assertions.assertTrue(publies.stream().allMatch(ligne -> ligne.getVersionRapport() == 2));
        // Publié mais pas encore réglé : le patient ne voit rien, ni dans l'ancien affichage ni en PDF.
        mvc.perform(get("/api/patient/Resultat_Analyse/afficher").header(HttpHeaders.AUTHORIZATION, portail))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        String resultatsPatient = "/api/patient/laboratoire/resultats";
        mvc.perform(get(resultatsPatient).header(HttpHeaders.AUTHORIZATION, portail))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(analyseId))
                .andExpect(jsonPath("$[0].disponible").value(false)).andExpect(jsonPath("$[0].montant").value(1200));
        mvc.perform(get(resultatsPatient + "/" + analyseId + "/pdf").header(HttpHeaders.AUTHORIZATION, portail))
                .andExpect(status().isPaymentRequired());
        mvc.perform(get(resultatsPatient).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isForbidden());
        mvc.perform(get(demande + "/rapports/2").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.regle").value(false));
        mvc.perform(get("/api/tableau-de-bord/laboratoire").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.A_VALIDER").value(0))
                .andExpect(jsonPath("$.VALIDEE").value(1));
        // La consultation était déjà réglée : l'analyse est sur la facture depuis sa prescription, le reste dû est l'analyse
        // (l'ajout manuel ne la double pas).
        mvc.perform(post(facturePath + "/analyses/" + analyseId).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.reste").value(1200));
        mvc.perform(post(facturePath + "/lignes").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"libelle\":\"Acte tardif\",\"quantite\":1,\"prixUnitaire\":500}"))
                .andExpect(status().isConflict());
        mvc.perform(get(resultatsPatient + "/" + analyseId + "/pdf").header(HttpHeaders.AUTHORIZATION, portail))
                .andExpect(status().isPaymentRequired());
        mvc.perform(post(facturePath + "/paiements").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"montant\":1200,\"mode\":\"ESPECES\",\"reference\":\"4c1d7a52-8e0b-4b3e-9a7d-2f6c1e0b9a11\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.reste").value(0));
        mvc.perform(get("/api/patient/Resultat_Analyse/afficher").header(HttpHeaders.AUTHORIZATION, portail))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].versionRapport").value(2))
                .andExpect(jsonPath("$[1].versionRapport").value(2))
                .andExpect(jsonPath("$[2]").doesNotExist());
        mvc.perform(get(resultatsPatient).header(HttpHeaders.AUTHORIZATION, portail))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].disponible").value(true))
                .andExpect(jsonPath("$[0].message").doesNotExist());
        byte[] pdf = mvc.perform(get(resultatsPatient + "/" + analyseId + "/pdf").header(HttpHeaders.AUTHORIZATION, portail))
                .andExpect(status().isOk()).andExpect(header().string(HttpHeaders.CONTENT_TYPE, "application/pdf"))
                .andReturn().getResponse().getContentAsByteArray();
        org.junit.jupiter.api.Assertions.assertEquals("%PDF", new String(pdf, 0, 4, StandardCharsets.ISO_8859_1));
        mvc.perform(get(demande + "/rapports/2").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.regle").value(true));
        mvc.perform(post("/api/receptionniste/analyse/payer/" + analyseId).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().is4xxClientError());

        String ordonnances = "/api/medecin/prescriptions";
        String ordonnance = mvc.perform(post(ordonnances + "/ajouter").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                                "patient", Map.of("id", patient.getId()), "commentaire", "Ordonnance de démonstration, sans usage clinique"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.patient.id").value(patient.getId().intValue()))
                .andReturn().getResponse().getContentAsString();
        int ordonnanceId = json.readTree(ordonnance).get("id").asInt();
        String produit = "Paracétamol (exemple fictif)";
        String lignePrescrite = mvc.perform(post("/api/medecin/prescriptionDetail/ajouter").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                                "prescription", Map.of("id", ordonnanceId), "nomMedicament", produit,
                                "dosage", "Donnée de simulation", "instructions", "Délivrance fictive"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.nomMedicament").value(produit))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(get("/api/medecin/prescriptionDetail/prescription/" + ordonnanceId).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].instructions").value("Délivrance fictive"));
        String stock = mvc.perform(post("/api/pharmacie/lots").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("produit", produit,
                                "presentation", "Boîte de démonstration", "numeroLot", "DEMO-PARA-01", "quantite", 12,
                                "peremption", java.time.LocalDate.now().plusYears(1).toString()))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String pharmacie = "/api/pharmacie/ordonnances/" + ordonnanceId;
        mvc.perform(get(pharmacie).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.lignes[0].produit").value(produit));
        mvc.perform(post(pharmacie + "/delivrances").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                                "detailId", json.readTree(lignePrescrite).get("id").asInt(), "lotId", json.readTree(stock).get("id").asLong(),
                                "quantite", 1, "quantiteAutorisee", 1, "reference", java.util.UUID.randomUUID().toString()))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.lignes[0].remise").value(1));
        mvc.perform(get("/api/pharmacie/lots").param("recherche", produit).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].disponible").value(11));
        mvc.perform(get("/api/patient/Prescription/afficher").header(HttpHeaders.AUTHORIZATION, portail))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(ordonnanceId));
        var medecinRdv = new Gestion.Clinique.Samake.Model.Utilisateur();
        medecinRdv.setNom("Rendezvous");
        medecinRdv.setEmail("medecin-rdv@example.test");
        medecinRdv.setRoleType(roles.findByNom("MEDECIN").orElseThrow());
        long medecinRdvId = utilisateursLabo.save(medecinRdv).getId();
        mvc.perform(post("/api/agenda/plages").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("medecinId", medecinRdvId,
                                "jour", java.time.LocalDate.now().plusDays(1), "debut", "09:00", "fin", "12:00"))))
                .andExpect(status().isCreated());
        String creneau = json.readTree(mvc.perform(get("/api/patient/EmploisDuTemps/afficher").header(HttpHeaders.AUTHORIZATION, portail))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("Disponible"))
                .andReturn().getResponse().getContentAsString()).get(0).toString();
        String rendezVous = mvc.perform(post("/api/patient/rendezvous/demander").header(HttpHeaders.AUTHORIZATION, portail)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                                "emploiDuTempsId", json.readTree(creneau).get("id").asLong(), "description", "Consultation de suivi",
                                "heureDebut", "09:30:00", "heureFin", "10:00:00"))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.statut").value("En attente"))
                .andReturn().getResponse().getContentAsString();
        long rendezVousId = json.readTree(rendezVous).get("id").asLong();
        mvc.perform(put("/api/agenda/rendez-vous/" + rendezVousId + "/confirmer").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.statut").value("Confirmé"));
        mvc.perform(get("/api/patient/rendezvous/mes-rendezvous").header(HttpHeaders.AUTHORIZATION, portail))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value((int) rendezVousId));
    }

    @Test
    void delivrerParLotSansDepasserLeSoldeEtCorrigerLeStock() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        Patient patient = new Patient();
        patient.setNom("Patient démo pharmacie");
        patient = patients.save(patient);
        String produit = "Produit fictif";
        String prescription = mvc.perform(post("/api/medecin/prescriptions/ajouter").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("patient", Map.of("id", patient.getId()),
                                "prescriptionDetails", java.util.List.of(Map.of("nomMedicament", produit))))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var ordonnance = json.readTree(prescription);
        String path = "/api/pharmacie/ordonnances/" + ordonnance.get("id").asInt();
        mvc.perform(get("/api/medecin/analyses/page").param("q", "aucune_analyse%").header(HttpHeaders.AUTHORIZATION, admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        String typeAnalyse = mvc.perform(post("/api/laborantin/type-analyses/ajouter").header(HttpHeaders.AUTHORIZATION, admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"nom\":\"Glycémie fictive\",\"prix\":3000}"))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        // Écran « Analyses » : le patient et le type sont envoyés par leur seul identifiant.
        mvc.perform(post("/api/medecin/analyses/ajouter").header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("appareilUtilise", "Automate fictif", "patient", Map.of("id", patient.getId()),
                        "typeAnalyse", Map.of("id", json.readTree(typeAnalyse).get("id").asInt())))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.patient.id").value(patient.getId().intValue()));
        mvc.perform(get("/api/medecin/analyses/page").param("q", "glycémie fictive").header(HttpHeaders.AUTHORIZATION, admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1));
        mvc.perform(get("/api/laborantin/resultats-examens/page").param("q", "aucun_resultat%").header(HttpHeaders.AUTHORIZATION, admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        // Écran « Médicaments » : la ligne est rattachée à l'ordonnance passée en paramètre.
        mvc.perform(post("/api/medecin/prescriptionDetail/ajouter").header(HttpHeaders.AUTHORIZATION, admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"nomMedicament\":\"Sans ordonnance\"}"))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/api/medecin/prescriptionDetail/ajouter").param("prescriptionId", ordonnance.get("id").asText())
                .header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"nomMedicament\":\"Paracétamol fictif\",\"dosage\":\"500 mg\",\"heurePremierDose\":\"08:00\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.nomMedicament").value("Paracétamol fictif"));
        mvc.perform(get("/api/medecin/prescriptionDetail/prescription/" + ordonnance.get("id").asInt())
                .header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        int ligne = ordonnance.get("prescriptionDetails").get(0).get("id").asInt();
        String lots = "/api/pharmacie/lots";
        var reception = new java.util.HashMap<String, Object>(Map.of("produit", produit, "presentation", "Boîte fictive",
                "numeroLot", "LOT-TEST", "peremption", java.time.LocalDate.now().plusYears(1).toString(), "quantite", 10));
        String nouveauLot = mvc.perform(post(lots).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(reception)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.disponible").value(10))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(post(lots).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(reception)))
                .andExpect(status().isConflict());
        reception.put("numeroLot", "LOT-EXPIRE");
        reception.put("peremption", java.time.LocalDate.now().minusDays(2).toString());
        mvc.perform(post(lots).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(reception)))
                .andExpect(status().isBadRequest());

        long lotId = json.readTree(nouveauLot).get("id").asLong();
        var remise = new java.util.HashMap<String, Object>(Map.of("detailId", ligne, "lotId", lotId, "quantite", 3,
                "quantiteAutorisee", 5, "reference", java.util.UUID.randomUUID().toString()));
        String operation = path + "/delivrances";
        mvc.perform(post(operation).header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("detailId", ligne, "lotId", lotId, "quantite", 11,
                                "quantiteAutorisee", 11, "reference", java.util.UUID.randomUUID().toString()))))
                .andExpect(status().isConflict());
        String resultat = mvc.perform(post(operation).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(remise)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.lignes[0].remise").value(3))
                .andReturn().getResponse().getContentAsString();
        long mouvement = json.readTree(resultat).get("lignes").get(0).get("mouvements").get(0).get("id").asLong();
        mvc.perform(post(operation).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(remise)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.lignes[0].mouvements.length()").value(1));
        remise.put("reference", java.util.UUID.randomUUID().toString());
        mvc.perform(post(operation).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(remise)))
                .andExpect(status().isConflict());
        mvc.perform(get(lots).param("recherche", produit).param("disponible", "true").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].disponible").value(7));

        for (int tentative = 0; tentative < 2; tentative++) {
            mvc.perform(post(operation + "/" + mouvement + "/annuler").header(HttpHeaders.AUTHORIZATION, admin)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"Erreur de saisie\"}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.lignes[0].remise").value(0))
                    .andExpect(jsonPath("$.lignes[0].mouvements[0].motifAnnulation").value("Erreur de saisie"));
        }
        mvc.perform(get(lots).param("recherche", produit).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].disponible").value(10));
    }

    @Test
    void pharmacieReferentielFacturationEtAlertes() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        String medicaments = "/api/pharmacie/medicaments";
        String fiche = json.writeValueAsString(Map.of("nom", "Amoxicilline fictive", "forme", "Gélule", "dosage", "500 mg",
                "presentation", "Boîte de 12 (démo)", "prixVente", 750, "seuilAlerte", 20));
        String cree = mvc.perform(post(medicaments).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(fiche))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.stock").value(0))
                .andExpect(jsonPath("$.stockBas").value(true))
                .andReturn().getResponse().getContentAsString();
        long medicamentId = json.readTree(cree).get("id").asLong();
        mvc.perform(post(medicaments).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(fiche.replace("Amoxicilline", "AMOXICILLINE")))
                .andExpect(status().isConflict());
        mvc.perform(post(medicaments).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(fiche.replace("750", "7.5").replace("fictive", "bis")))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/pharmacie/alertes").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stockBas[?(@.nom == 'Amoxicilline fictive')]").exists());

        // Réception depuis le référentiel : le nom et la présentation viennent de la fiche.
        String lot = mvc.perform(post("/api/pharmacie/lots").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                                "medicamentId", medicamentId, "numeroLot", "AMX-DEMO-1", "quantite", 30,
                                "peremption", java.time.LocalDate.now().plusDays(30).toString()))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.produit").value("Amoxicilline fictive"))
                .andExpect(jsonPath("$.presentation").value("Boîte de 12 (démo)"))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(get(medicaments).param("recherche", "amoxicilline").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].stock").value(30))
                .andExpect(jsonPath("$[0].stockBas").value(false));
        mvc.perform(put(medicaments + "/" + medicamentId).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(fiche.replace("Amoxicilline fictive", "Autre nom")))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/pharmacie/alertes/peremptions").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.numeroLot == 'AMX-DEMO-1')]").exists());

        Patient patient = new Patient();
        patient.setNom("Patient démo facturation pharmacie");
        patient = patients.save(patient);
        String prescription = mvc.perform(post("/api/medecin/prescriptions/ajouter").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("patient", Map.of("id", patient.getId()),
                                "prescriptionDetails", java.util.List.of(Map.of("nomMedicament", "Amoxicilline fictive"))))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var ordonnance = json.readTree(prescription);
        String path = "/api/pharmacie/ordonnances/" + ordonnance.get("id").asInt();
        int ligne = ordonnance.get("prescriptionDetails").get(0).get("id").asInt();
        String delivre = mvc.perform(post(path + "/delivrances").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                                "detailId", ligne, "lotId", json.readTree(lot).get("id").asLong(), "quantite", 12,
                                "quantiteAutorisee", 12, "reference", java.util.UUID.randomUUID().toString()))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.lignes[0].montant").value(9000))
                .andExpect(jsonPath("$.lignes[0].mouvements[0].prixUnitaire").value(750))
                .andExpect(jsonPath("$.facturation.reste").value(9000))
                .andReturn().getResponse().getContentAsString();
        long mouvement = json.readTree(delivre).get("lignes").get(0).get("mouvements").get(0).get("id").asLong();
        // Le stock restant (18) passe sous le seuil de 20 : l'alerte réapparaît.
        mvc.perform(get("/api/pharmacie/alertes/stock-bas").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.nom == 'Amoxicilline fictive')].stock").value(18));

        String reglement = "{\"montant\":5000,\"mode\":\"ESPECES\",\"reference\":\"7d1e2b9a-3c4f-4e5a-8b6c-9d0e1f2a3b4c\"}";
        mvc.perform(post(path + "/paiements").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(reglement.replace("5000", "9001")))
                .andExpect(status().isConflict());
        String paye = mvc.perform(post(path + "/paiements").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(reglement))
                .andExpect(status().isOk()).andExpect(jsonPath("$.facturation.encaisse").value(5000))
                .andExpect(jsonPath("$.facturation.reste").value(4000))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(post(path + "/paiements").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(reglement))
                .andExpect(status().isOk()).andExpect(jsonPath("$.facturation.paiements.length()").value(1));
        mvc.perform(post(path + "/paiements").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"montant\":4000,\"mode\":\"MOBILE_MONEY\",\"reference\":\"8e2f3c0b-4d5a-4f6b-9c7d-0e1f2a3b4c5d\"}"))
                .andExpect(status().isBadRequest());
        // Une délivrance déjà encaissée ne se corrige qu'après annulation du règlement.
        mvc.perform(post(path + "/delivrances/" + mouvement + "/annuler").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"Erreur de lot\"}"))
                .andExpect(status().isConflict());
        long reglementId = json.readTree(paye).get("facturation").get("paiements").get(0).get("id").asLong();
        mvc.perform(post(path + "/paiements/" + reglementId + "/annuler").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"Erreur de montant\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.facturation.encaisse").value(0))
                .andExpect(jsonPath("$.facturation.paiements[0].motifAnnulation").value("Erreur de montant"));
        mvc.perform(post(path + "/delivrances/" + mouvement + "/annuler").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"Erreur de lot\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.facturation.total").value(0));
    }

    @Test
    void staffPermissionsApplyToExistingSessionsAndAdminCanManageThem() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        Departement departement = new Departement();
        departement.setNom("Accueil");
        Long departementId = departements.save(departement).getId();
        Long roleId = roles.findByNom("RECEPTIONNISTE").orElseThrow().getId();

        mvc.perform(get("/api/admin/permissions").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0]").value("ACCUEIL.READ"));

        String created = mvc.perform(account(HttpMethod.POST, "/api/admin/utilisateurs/ajouter", admin, departementId, roleId)
                        .param("motDePasse", "test-staff-password").param("permissions", "[\"ACCUEIL.READ\"]"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.permissions[0]").value("ACCUEIL.READ"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        long staffId = json.readTree(created).get("id").asLong();
        String staff = premiereConnexion("accueil@example.test", "test-staff-password");
        String edit = "/api/admin/utilisateurs/modifier/" + staffId;

        mvc.perform(get("/api/receptionniste/ticket/afficherTous")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/receptionniste/ticket/afficherTous").header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isOk());
        mvc.perform(get("/api/receptionniste/ticket/patients").header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/triage/tickets/1").header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/caisse/tickets").header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/pharmacie/lots").header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isForbidden());
        mvc.perform(multipart("/api/laboratoire/types/1/references/imports").file(csv("ligne de test"))
                        .header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/receptionniste/ticket/Creer").header(HttpHeaders.AUTHORIZATION, staff)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/medecin/patients/afficherTous").header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/permissions").header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isForbidden());
        mvc.perform(account(HttpMethod.PUT, edit, admin, departementId, roleId).param("permissions", "[\"ROLE_ADMIN\"]"))
                .andExpect(status().isBadRequest());
        String droits = "/api/admin/permissions/comptes/" + staffId;
        mvc.perform(put(droits).header(HttpHeaders.AUTHORIZATION, staff)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"permissions\":[\"CAISSE.READ\"]}"))
                .andExpect(status().isForbidden());
        mvc.perform(put(droits).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put(droits).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"permissions\":[\"ROLE_ADMIN\"]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put(droits).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"permissions\":[]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.permissions").isEmpty())
                .andExpect(jsonPath("$.permissionsPersonnalisees").value(true));
        mvc.perform(account(HttpMethod.PUT, edit, admin, departementId, roleId))
                .andExpect(status().isOk()).andExpect(jsonPath("$.permissions").isEmpty());
        mvc.perform(get("/api/auth/permissions").header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isOk()).andExpect(jsonPath("$.permissions").isEmpty());
        mvc.perform(get("/api/receptionniste/ticket/afficherTous").header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isForbidden());
        mvc.perform(put(droits).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"permissions\":null}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.permissionsPersonnalisees").value(false));
        mvc.perform(get("/api/receptionniste/ticket/afficherTous").header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isOk());
        // Un réceptionniste ne peut pas annuler un encaissement, ni par défaut ni par droit personnalisé.
        mvc.perform(get("/api/auth/permissions").header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isOk()).andExpect(jsonPath("$.permissions", org.hamcrest.Matchers.hasItem("CAISSE.CREATE")))
                .andExpect(jsonPath("$.permissions", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("CAISSE.UPDATE"))));
        mvc.perform(put(droits).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"permissions\":[\"CAISSE.READ\",\"CAISSE.UPDATE\"]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/caisse/tickets/1/facture/paiements/1/annuler").header(HttpHeaders.AUTHORIZATION, staff)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"Essai\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void hospitalisationAdmissionTransfertSortieEtFacturation() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        String base = "/api/hospitalisation";
        String plan = envoyer(admin, base + "/unites", Map.of("nom", "Médecine (démo hospitalisation)"), 201);
        long uniteId = trouver(json.readTree(plan).get("unites"), "nom", "Médecine (démo hospitalisation)").get("id").asLong();
        envoyer(admin, base + "/unites", Map.of("nom", "MÉDECINE (démo hospitalisation)"), 409);
        plan = envoyer(admin, base + "/chambres", Map.of("uniteId", uniteId, "numero", "H101", "categorie", "COMMUNE",
                "tarifNuitee", 5000, "nombreLits", 2), 201);
        var chambre = trouver(trouver(json.readTree(plan).get("unites"), "id", String.valueOf(uniteId)).get("chambres"), "numero", "H101");
        long chambreId = chambre.get("id").asLong();
        long lit1 = chambre.get("lits").get(0).get("id").asLong();
        long lit2 = chambre.get("lits").get(1).get("id").asLong();
        envoyer(admin, base + "/chambres", Map.of("uniteId", uniteId, "numero", "H102", "tarifNuitee", 2.5), 400);

        Patient patient = new Patient();
        patient.setNom("Patient démo hospitalisation");
        patient = patients.save(patient);
        Patient autre = new Patient();
        autre.setNom("Autre patient hospitalisation");
        autre = patients.save(autre);

        // Admission : au moins une nuitée est due dès l'entrée, au tarif de la chambre.
        String admis = envoyer(admin, base + "/sejours", Map.of("patientId", patient.getId(), "litId", lit1,
                "motif", "Paludisme grave"), 201);
        long sejour = json.readTree(admis).get("id").asLong();
        String chemin = base + "/sejours/" + sejour;
        mvc.perform(get(chemin).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.enCours").value(true)).andExpect(jsonPath("$.facturation.nuitees").value(5000))
                .andExpect(jsonPath("$.facturation.reste").value(5000));
        envoyer(admin, base + "/sejours", Map.of("patientId", patient.getId(), "litId", lit2, "motif", "Doublon"), 409);
        envoyer(admin, base + "/sejours", Map.of("patientId", autre.getId(), "litId", lit1, "motif", "Lit occupé"), 409);

        // Transfert : l'ancien lit part au nettoyage, le tarif reste celui figé au placement.
        envoyer(admin, chemin + "/transfert", Map.of("litId", lit2, "motif", "Rapprochement du poste de soins"), 200);
        mvc.perform(put(base + "/chambres/" + chambreId).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                                "numero", "H101", "categorie", "COMMUNE", "tarifNuitee", 8000))))
                .andExpect(status().isOk());
        envoyer(admin, base + "/sejours", Map.of("patientId", autre.getId(), "litId", lit1, "motif", "Nettoyage"), 409);
        String dossier = envoyer(admin, chemin + "/actes", Map.of("libelle", "Perfusion", "quantite", 2, "prixUnitaire", 1500), 200);
        var vue = json.readTree(dossier);
        org.junit.jupiter.api.Assertions.assertEquals(2, vue.get("placements").size());
        org.junit.jupiter.api.Assertions.assertEquals(5000, vue.get("facturation").get("nuitees").asLong());
        org.junit.jupiter.api.Assertions.assertEquals(8000, vue.get("facturation").get("total").asLong());
        long acte = vue.get("actes").get(0).get("id").asLong();

        String reference = java.util.UUID.randomUUID().toString();
        envoyer(admin, chemin + "/paiements", Map.of("montant", 9000, "mode", "ESPECES", "reference", reference), 409);
        envoyer(admin, chemin + "/paiements", Map.of("montant", 8000, "mode", "MOBILE_MONEY", "reference", reference), 400);
        envoyer(admin, chemin + "/paiements", Map.of("montant", 8000, "mode", "ESPECES", "reference", reference), 200);
        String paye = envoyer(admin, chemin + "/paiements", Map.of("montant", 8000, "mode", "ESPECES", "reference", reference), 200);
        org.junit.jupiter.api.Assertions.assertEquals(0, json.readTree(paye).get("facturation").get("reste").asLong());
        org.junit.jupiter.api.Assertions.assertEquals(1, json.readTree(paye).get("facturation").get("paiements").size());
        envoyer(admin, chemin + "/actes/" + acte + "/annuler", Map.of("motif", "Erreur"), 409);

        // Sortie : le séjour est clos, plus d'acte possible, le lit attend son nettoyage.
        envoyer(admin, chemin + "/sortie", Map.of("mode", "DOMICILE", "resume", "Guéri"), 200);
        envoyer(admin, chemin + "/actes", Map.of("libelle", "Tardif", "quantite", 1, "prixUnitaire", 100), 409);
        envoyer(admin, base + "/lits/" + lit1 + "/etat", Map.of("etat", "OCCUPE"), 400);
        plan = envoyer(admin, base + "/lits/" + lit1 + "/etat", Map.of("etat", "LIBRE"), 200);
        var lits = trouver(trouver(json.readTree(plan).get("unites"), "id", String.valueOf(uniteId)).get("chambres"), "numero", "H101")
                .get("lits");
        org.junit.jupiter.api.Assertions.assertEquals("LIBRE", trouver(lits, "id", String.valueOf(lit1)).get("etat").asText());
        org.junit.jupiter.api.Assertions.assertEquals("NETTOYAGE", trouver(lits, "id", String.valueOf(lit2)).get("etat").asText());
        mvc.perform(get(base + "/sejours").param("enCours", "false").param("recherche", "démo hospitalisation")
                        .header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(sejour))
                .andExpect(jsonPath("$[0].modeSortie").value("DOMICILE"));
        envoyer(admin, base + "/sejours", Map.of("patientId", patient.getId(), "litId", lit1, "motif", "Réadmission"), 201);
    }

    @Test
    void assurancePriseEnChargeBordereauRejetEtRecouvrement() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        String base = "/api/assurances";
        var organismes = json.readTree(envoyer(admin, base + "/organismes", Map.of("nom", "AMO démo tiers payant", "type", "AMO",
                "delaiPaiementJours", 30), 201));
        long organismeId = trouver(organismes, "nom", "AMO démo tiers payant").get("id").asLong();
        envoyer(admin, base + "/conventions", Map.of("organismeId", organismeId, "nom", "Convention 80 %", "tauxActes", 80,
                "tauxPharmacie", 80, "tauxHospitalisation", 120), 400);
        organismes = json.readTree(envoyer(admin, base + "/conventions", Map.of("organismeId", organismeId, "nom", "Convention 80 %",
                "tauxActes", 80, "tauxPharmacie", 70, "tauxHospitalisation", 80, "plafondParDocument", 10000), 201));
        long conventionId = trouver(organismes, "id", String.valueOf(organismeId)).get("conventions").get(0).get("id").asLong();

        Patient patient = new Patient();
        patient.setNom("Assuré démo tiers payant");
        patient = patients.save(patient);
        Patient autre = new Patient();
        autre.setNom("Autre assuré tiers payant");
        autre = patients.save(autre);
        var couvertures = json.readTree(envoyer(admin, base + "/patients/" + patient.getId() + "/couvertures",
                Map.of("conventionId", conventionId, "numeroAssure", "AMO-0001"), 201));
        long couverture = couvertures.get(0).get("id").asLong();
        envoyer(admin, base + "/patients/" + autre.getId() + "/couvertures",
                Map.of("conventionId", conventionId, "numeroAssure", "AMO-0002", "qualite", "ENFANT"), 400);

        // Séjour de 15 000 F : 80 % = 12 000 F, ramenés au plafond de 10 000 F ; le patient doit 5 000 F.
        String plan = envoyer(admin, "/api/hospitalisation/unites", Map.of("nom", "Chirurgie (démo assurance)"), 201);
        long uniteId = trouver(json.readTree(plan).get("unites"), "nom", "Chirurgie (démo assurance)").get("id").asLong();
        plan = envoyer(admin, "/api/hospitalisation/chambres", Map.of("uniteId", uniteId, "numero", "A1", "categorie", "COMMUNE",
                "tarifNuitee", 10000, "nombreLits", 1), 201);
        long lit = trouver(trouver(json.readTree(plan).get("unites"), "id", String.valueOf(uniteId)).get("chambres"), "numero", "A1")
                .get("lits").get(0).get("id").asLong();
        long sejour = json.readTree(envoyer(admin, "/api/hospitalisation/sejours", Map.of("patientId", patient.getId(), "litId", lit,
                "motif", "Appendicectomie"), 201)).get("id").asLong();
        String chemin = "/api/hospitalisation/sejours/" + sejour;
        long acte = json.readTree(envoyer(admin, chemin + "/actes", Map.of("libelle", "Bloc", "quantite", 1, "prixUnitaire", 5000), 200))
                .get("actes").get(0).get("id").asLong();

        String pec = base + "/prises-en-charge/SEJOUR/" + sejour;
        mvc.perform(get(pec).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isNoContent());
        envoyer(admin, pec, Map.of("couvertureId", 999999), 404);
        var vue = json.readTree(envoyer(admin, pec, Map.of("couvertureId", couverture, "numeroBon", "BON-77"), 201));
        org.junit.jupiter.api.Assertions.assertEquals(10000, vue.get("partAssureur").asLong());
        envoyer(admin, pec, Map.of("couvertureId", couverture), 409);
        mvc.perform(get(chemin).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.facturation.partAssureur").value(10000))
                .andExpect(jsonPath("$.facturation.reste").value(5000))
                .andExpect(jsonPath("$.facturation.priseEnCharge.numeroBon").value("BON-77"));

        String reference = java.util.UUID.randomUUID().toString();
        envoyer(admin, chemin + "/paiements", Map.of("montant", 6000, "mode", "ESPECES", "reference", reference), 409);
        envoyer(admin, chemin + "/paiements", Map.of("montant", 5000, "mode", "ESPECES", "reference", reference), 200);

        // Le bordereau n'accepte que les séjours terminés dont la part patient est soldée.
        java.time.LocalDate jour = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Bamako"));
        Map<String, Object> periode = Map.of("organismeId", organismeId, "debut", jour.minusDays(1).toString(), "fin", jour.toString());
        envoyer(admin, base + "/bordereaux", periode, 409);
        envoyer(admin, chemin + "/sortie", Map.of("mode", "DOMICILE", "resume", "Suites simples"), 200);
        var bordereau = json.readTree(envoyer(admin, base + "/bordereaux", periode, 201));
        long bordereauId = bordereau.get("resume").get("id").asLong();
        org.junit.jupiter.api.Assertions.assertEquals(10000, bordereau.get("resume").get("montant").asLong());
        org.junit.jupiter.api.Assertions.assertTrue(bordereau.get("resume").get("numero").asText().startsWith("BRD-"));
        long ligne = bordereau.get("lignes").get(0).get("id").asLong();
        // Ce qui s'imprime pour l'organisme : destinataire, qualité de l'assuré et convention.
        org.junit.jupiter.api.Assertions.assertEquals("ASSURE_PRINCIPAL", bordereau.get("lignes").get(0).get("qualite").asText());
        org.junit.jupiter.api.Assertions.assertFalse(bordereau.get("lignes").get(0).get("convention").asText().isBlank());
        org.junit.jupiter.api.Assertions.assertTrue(bordereau.get("destinataire").get("delaiPaiementJours").asInt() > 0);

        // Une fois facturé, le document est verrouillé.
        envoyer(admin, chemin + "/actes/" + acte + "/annuler", Map.of("motif", "Erreur"), 409);
        mvc.perform(delete(pec).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isConflict());

        String b = base + "/bordereaux/" + bordereauId;
        String paiement = java.util.UUID.randomUUID().toString();
        envoyer(admin, b + "/paiements", Map.of("montant", 8000, "mode", "VIREMENT", "reference", paiement, "referenceExterne", "VIR-1"), 409);
        envoyer(admin, b + "/lignes/" + ligne + "/rejet", Map.of("montant", 2000, "motif", "Acte non couvert"), 409);
        envoyer(admin, b + "/envoyer", Map.of(), 200);
        bordereau = json.readTree(envoyer(admin, b + "/lignes/" + ligne + "/rejet", Map.of("montant", 2000, "motif", "Acte non couvert"), 200));
        org.junit.jupiter.api.Assertions.assertEquals(8000, bordereau.get("resume").get("reste").asLong());
        envoyer(admin, b + "/paiements", Map.of("montant", 9000, "mode", "ESPECES", "reference", paiement), 409);
        envoyer(admin, b + "/paiements", Map.of("montant", 8000, "mode", "VIREMENT", "reference", paiement), 400);
        bordereau = json.readTree(envoyer(admin, b + "/paiements", Map.of("montant", 8000, "mode", "VIREMENT", "reference", paiement,
                "referenceExterne", "VIR-1"), 200));
        org.junit.jupiter.api.Assertions.assertEquals("REGLE", bordereau.get("resume").get("statut").asText());
        org.junit.jupiter.api.Assertions.assertEquals(0, bordereau.get("resume").get("reste").asLong());
        long recouvrement = bordereau.get("paiements").get(0).get("id").asLong();
        bordereau = json.readTree(envoyer(admin, b + "/paiements/" + recouvrement + "/annuler", Map.of("motif", "Chèque rejeté"), 200));
        org.junit.jupiter.api.Assertions.assertEquals("ENVOYE", bordereau.get("resume").get("statut").asText());

        // Le rejet ne retombe pas sur le patient : sa part reste de 5 000 F, déjà soldée.
        mvc.perform(get(chemin).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.facturation.reste").value(0));
        String creances = mvc.perform(get(base + "/creances").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        var creance = trouver(json.readTree(creances), "organismeId", String.valueOf(organismeId));
        org.junit.jupiter.api.Assertions.assertEquals(8000, creance.get("enAttente").asLong());
    }

    @Test
    void soinsInfirmiersPlanAdministrationsStockEtFacturation() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        var zone = java.time.ZoneId.of("Africa/Bamako");
        var prevue = java.time.ZonedDateTime.now(zone).minusMinutes(30).truncatedTo(java.time.temporal.ChronoUnit.MINUTES);
        String jour = prevue.toLocalDate().toString();
        String horaire = prevue.toLocalTime().toString();

        long medicamentId = json.readTree(envoyer(admin, "/api/pharmacie/medicaments", Map.of("nom", "Ceftriaxone soins démo",
                "forme", "Injectable", "dosage", "1 g", "presentation", "Flacon", "prixVente", 2500, "seuilAlerte", 0), 201)).get("id").asLong();
        long lot = json.readTree(envoyer(admin, "/api/pharmacie/lots", Map.of("medicamentId", medicamentId, "numeroLot", "CEF-SOINS-1",
                "quantite", 3, "peremption", java.time.LocalDate.now().plusMonths(6).toString()), 201)).get("id").asLong();

        String plan = envoyer(admin, "/api/hospitalisation/unites", Map.of("nom", "Médecine (démo soins)"), 201);
        long uniteId = trouver(json.readTree(plan).get("unites"), "nom", "Médecine (démo soins)").get("id").asLong();
        plan = envoyer(admin, "/api/hospitalisation/chambres", Map.of("uniteId", uniteId, "numero", "S1", "categorie", "COMMUNE",
                "tarifNuitee", 4000, "nombreLits", 1), 201);
        long lit = trouver(trouver(json.readTree(plan).get("unites"), "id", String.valueOf(uniteId)).get("chambres"), "numero", "S1")
                .get("lits").get(0).get("id").asLong();
        Patient patient = new Patient();
        patient.setNom("Patient démo soins");
        patient = patients.save(patient);
        long sejour = json.readTree(envoyer(admin, "/api/hospitalisation/sejours", Map.of("patientId", patient.getId(), "litId", lit,
                "motif", "Méningite"), 201)).get("id").asLong();
        String base = "/api/soins/sejours/" + sejour;

        // Plan : un médicament fourni par la clinique, un médicament acheté dehors, un soin tarifé « si besoin ».
        envoyer(admin, base + "/lignes", Map.of("type", "MEDICAMENT", "provenance", "STRUCTURE", "libelle", "Sans référentiel"), 400);
        envoyer(admin, base + "/lignes", Map.of("type", "MEDICAMENT", "provenance", "PATIENT", "libelle", "Artésunate", "horaires", java.util.List.of("8h")), 400);
        envoyer(admin, base + "/lignes", Map.of("type", "MEDICAMENT", "provenance", "STRUCTURE", "medicamentId", medicamentId,
                "dose", "1 g", "voie", "INTRAVEINEUSE", "horaires", java.util.List.of(horaire), "debut", jour), 201);
        envoyer(admin, base + "/lignes", Map.of("type", "MEDICAMENT", "provenance", "PATIENT", "libelle", "Artésunate 60 mg (acheté par la famille)",
                "voie", "INTRAVEINEUSE", "horaires", java.util.List.of(horaire), "debut", jour), 201);
        var fiche = json.readTree(envoyer(admin, base + "/lignes", Map.of("type", "SOIN", "libelle", "Pansement", "tarif", 1000), 201));
        long ceftriaxone = trouver(fiche.get("lignes"), "provenance", "STRUCTURE").get("id").asLong();
        long artesunate = trouver(fiche.get("lignes"), "provenance", "PATIENT").get("id").asLong();
        long pansement = trouver(fiche.get("lignes"), "type", "SOIN").get("id").asLong();
        org.junit.jupiter.api.Assertions.assertEquals(3, trouver(fiche.get("lignes"), "id", String.valueOf(ceftriaxone)).get("stock").asLong());

        fiche = json.readTree(mvc.perform(get(base).param("jour", jour).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        org.junit.jupiter.api.Assertions.assertEquals(2, fiche.get("planning").size());
        String heure = fiche.get("planning").get(0).get("heure").asText();
        org.junit.jupiter.api.Assertions.assertEquals("A_FAIRE", fiche.get("planning").get(0).get("etat").asText());

        // Prise du médicament fourni : une unité sort du lot et 2 500 F s'ajoutent au séjour, une seule fois.
        String reference = java.util.UUID.randomUUID().toString();
        Map<String, Object> prise = Map.of("prevueLe", heure, "statut", "ADMINISTRE", "reference", reference);
        fiche = json.readTree(envoyer(admin, "/api/soins/lignes/" + ceftriaxone + "/administrations", prise, 200));
        envoyer(admin, "/api/soins/lignes/" + ceftriaxone + "/administrations", prise, 200);
        envoyer(admin, "/api/soins/lignes/" + ceftriaxone + "/administrations", Map.of("prevueLe", heure, "statut", "ADMINISTRE",
                "reference", java.util.UUID.randomUUID().toString()), 409);
        envoyer(admin, "/api/soins/lignes/" + ceftriaxone + "/administrations", Map.of("prevueLe", prevue.plusMinutes(7).toInstant().toString(),
                "statut", "ADMINISTRE", "reference", java.util.UUID.randomUUID().toString()), 400);
        long administration = trouver(fiche.get("administrations"), "ligneId", String.valueOf(ceftriaxone)).get("id").asLong();
        org.junit.jupiter.api.Assertions.assertEquals(2, trouver(fiche.get("lignes"), "id", String.valueOf(ceftriaxone)).get("stock").asLong());

        // Médicament acheté dehors : administré et tracé, sans stock ni facturation. Un refus exige un motif.
        envoyer(admin, "/api/soins/lignes/" + artesunate + "/administrations", Map.of("prevueLe", heure, "statut", "REFUSE",
                "reference", java.util.UUID.randomUUID().toString()), 400);
        envoyer(admin, "/api/soins/lignes/" + artesunate + "/administrations", Map.of("prevueLe", heure, "statut", "ADMINISTRE",
                "reference", java.util.UUID.randomUUID().toString()), 200);
        envoyer(admin, "/api/soins/lignes/" + pansement + "/administrations", Map.of("statut", "ADMINISTRE",
                "reference", java.util.UUID.randomUUID().toString()), 200);
        String chemin = "/api/hospitalisation/sejours/" + sejour;
        mvc.perform(get(chemin).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.facturation.actes").value(3500)).andExpect(jsonPath("$.actes.length()").value(2));
        // L'acte d'une prise ne s'annule pas depuis le séjour : la fiche de soins remet aussi le stock.
        long acteSoin = json.readTree(mvc.perform(get(chemin).header(HttpHeaders.AUTHORIZATION, admin)).andReturn().getResponse()
                .getContentAsString()).get("actes").get(0).get("id").asLong();
        envoyer(admin, chemin + "/actes/" + acteSoin + "/annuler", Map.of("motif", "Essai"), 409);

        // Annulation : l'unité revient dans le lot et l'acte facturé est annulé.
        fiche = json.readTree(envoyer(admin, "/api/soins/administrations/" + administration + "/annuler", Map.of("motif", "Erreur de saisie"), 200));
        org.junit.jupiter.api.Assertions.assertEquals(3, trouver(fiche.get("lignes"), "id", String.valueOf(ceftriaxone)).get("stock").asLong());
        mvc.perform(get(chemin).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(jsonPath("$.facturation.actes").value(1000));
        mvc.perform(get("/api/pharmacie/lots").param("recherche", "Ceftriaxone soins").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].disponible").value(3));

        // Stock insuffisant : la prise est refusée, rien n'est facturé.
        long grosse = trouver(json.readTree(envoyer(admin, base + "/lignes", Map.of("type", "MEDICAMENT", "provenance", "STRUCTURE",
                "medicamentId", medicamentId, "quantiteParPrise", 5), 201)).get("lignes"), "quantiteParPrise", "5").get("id").asLong();
        envoyer(admin, "/api/soins/lignes/" + grosse + "/administrations", Map.of("statut", "ADMINISTRE",
                "reference", java.util.UUID.randomUUID().toString()), 409);

        // Surveillance et transmissions.
        envoyer(admin, base + "/constantes", Map.of(), 400);
        envoyer(admin, base + "/constantes", Map.of("tensionSystolique", 80, "tensionDiastolique", 120), 400);
        fiche = json.readTree(envoyer(admin, base + "/constantes", Map.of("temperature", 39.2, "tensionSystolique", 120,
                "tensionDiastolique", 80, "pouls", 104, "saturation", 96, "douleur", 4), 201));
        org.junit.jupiter.api.Assertions.assertEquals(39.2, fiche.get("constantes").get(0).get("temperature").asDouble());
        // Le dossier patient reprend les relevés de l'hospitalisation, pour ses courbes.
        String praticien = medecinLabo("medecin-soins");
        String ouverture = json.readTree(envoyer(praticien, "/api/dossiers/" + patient.getId() + "/ouvrir",
                Map.of("motDePasse", "mdp-medecin-soins"), 200)).get("jeton").asText();
        mvc.perform(get("/api/dossiers/" + patient.getId()).header(HttpHeaders.AUTHORIZATION, praticien)
                        .header("X-Ouverture-Dossier", ouverture)).andExpect(status().isOk())
                .andExpect(jsonPath("$.constantes[0].temperature").value(39.2))
                .andExpect(jsonPath("$.constantes[0].source").value("HOSPITALISATION"))
                .andExpect(jsonPath("$.hospitalisations[0].id").value(sejour))
                .andExpect(jsonPath("$.hospitalisations[0].enCours").value(true));
        // Feuille de température remplie automatiquement depuis les relevés.
        mvc.perform(get(base + "/temperature").header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.constantes[0].temperature").value(39.2)).andExpect(jsonPath("$.constantes[0].pouls").value(104))
                .andExpect(jsonPath("$.nom").isNotEmpty()).andExpect(jsonPath("$.allergies").exists());
        fiche = json.readTree(envoyer(admin, base + "/transmissions", Map.of("categorie", "CONSIGNE", "texte", "Surveiller la fièvre toutes les 4 h"), 201));
        org.junit.jupiter.api.Assertions.assertEquals("CONSIGNE", fiche.get("transmissions").get(0).get("categorie").asText());
        String tableau = mvc.perform(get("/api/soins/tableau").param("jour", jour).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        var ligneTableau = trouver(json.readTree(tableau), "sejourId", String.valueOf(sejour));
        org.junit.jupiter.api.Assertions.assertEquals(104, ligneTableau.get("derniereConstante").get("pouls").asInt());

        // Arrêt, puis sortie : le dossier de soins passe en lecture seule.
        envoyer(admin, "/api/soins/lignes/" + grosse + "/arret", Map.of(), 400);
        envoyer(admin, "/api/soins/lignes/" + grosse + "/arret", Map.of("motif", "Posologie erronée"), 200);
        envoyer(admin, "/api/soins/lignes/" + pansement + "/administrations", Map.of("statut", "ADMINISTRE",
                "reference", java.util.UUID.randomUUID().toString()), 200);
        envoyer(admin, chemin + "/sortie", Map.of("mode", "DOMICILE"), 200);
        envoyer(admin, base + "/transmissions", Map.of("texte", "Après sortie"), 409);
        mvc.perform(get(base).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk()).andExpect(jsonPath("$.enCours").value(false));
    }

    @Test
    void materniteGrossesseConsultationsAccouchementEtSuites() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        var aujourdHui = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Bamako"));
        Patient mere = new Patient();
        mere.setNom("Diarra");
        mere.setPrenom("Awa");
        mere.setSexe("Femme");
        mere = patients.save(mere);
        Patient homme = new Patient();
        homme.setNom("Traoré");
        homme.setSexe("Homme");
        homme = patients.save(homme);

        // Ouverture : DDR à 30 semaines, terme calculé à DDR + 280 jours, risques déduits des antécédents.
        var ddr = aujourdHui.minusWeeks(30);
        envoyer(admin, "/api/maternite/grossesses", Map.of("patientId", homme.getId(), "ddr", ddr.toString(), "gestite", 1), 400);
        envoyer(admin, "/api/maternite/grossesses", Map.of("patientId", mere.getId(), "ddr", ddr.toString(), "gestite", 1, "parite", 1), 400);
        var dossier = json.readTree(envoyer(admin, "/api/maternite/grossesses", Map.of("patientId", mere.getId(), "ddr", ddr.toString(),
                "gestite", 3, "parite", 1, "avortements", 1, "cesariennes", 1, "enfantsVivants", 1,
                "risques", java.util.List.of("DREPANOCYTOSE")), 201));
        long grossesse = dossier.get("id").asLong();
        String base = "/api/maternite/grossesses/" + grossesse;
        org.junit.jupiter.api.Assertions.assertEquals(ddr.plusDays(280).toString(), dossier.get("termePrevu").asText());
        org.junit.jupiter.api.Assertions.assertEquals(210, dossier.get("ageGestationnel").asInt());
        org.junit.jupiter.api.Assertions.assertTrue(dossier.get("risques").toString().contains("UTERUS_CICATRICIEL"));
        org.junit.jupiter.api.Assertions.assertTrue(dossier.get("risques").toString().contains("DREPANOCYTOSE"));
        envoyer(admin, "/api/maternite/grossesses", Map.of("patientId", mere.getId(), "ddr", ddr.toString(), "gestite", 3), 409);

        // CPN : tension élevée et protéinurie → alerte de pré-éclampsie ; dates incohérentes refusées.
        var cpn = new java.util.HashMap<String, Object>(Map.of("faiteLe", aujourdHui.toString(), "tensionSystolique", 150,
                "tensionDiastolique", 95, "proteinurie", "DEUX_CROIX", "hauteurUterine", 26, "bruitsCoeur", 140, "dosePaludisme", 2,
                "ferAcideFolique", true, "prochainRendezVous", aujourdHui.plusDays(14).toString()));
        dossier = json.readTree(envoyer(admin, base + "/consultations", cpn, 201));
        org.junit.jupiter.api.Assertions.assertEquals(1, dossier.get("consultations").get(0).get("numero").asInt());
        org.junit.jupiter.api.Assertions.assertEquals(210, dossier.get("consultations").get(0).get("ageGestationnel").asInt());
        org.junit.jupiter.api.Assertions.assertTrue(dossier.get("alertes").toString().contains("pré-éclampsie"));
        envoyer(admin, base + "/consultations", Map.of("faiteLe", aujourdHui.plusDays(1).toString()), 400);
        envoyer(admin, base + "/consultations", Map.of("prochainRendezVous", aujourdHui.minusDays(1).toString()), 400);
        envoyer(admin, base + "/consultations", Map.of("tensionSystolique", 120), 400);
        mvc.perform(get("/api/maternite/tableau").header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.indicateurs.aRisque").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));

        // Annulation de la CPN : l'alerte disparaît, la consultation suivante reprend le numéro 1.
        long premiere = dossier.get("consultations").get(0).get("id").asLong();
        envoyer(admin, "/api/maternite/consultations/" + premiere + "/annuler", Map.of("motif", ""), 400);
        dossier = json.readTree(envoyer(admin, "/api/maternite/consultations/" + premiere + "/annuler", Map.of("motif", "Mauvaise patiente"), 200));
        org.junit.jupiter.api.Assertions.assertFalse(dossier.get("alertes").toString().contains("pré-éclampsie"));
        dossier = json.readTree(envoyer(admin, base + "/consultations", Map.of("tensionSystolique", 110, "tensionDiastolique", 70,
                "hauteurUterine", 27, "poids", 64.5), 201));
        org.junit.jupiter.api.Assertions.assertEquals(1, trouver(dossier.get("consultations"), "annuleLe", "null").get("numero").asInt());

        // Accouchement : jumeaux dont un mort-né, hémorragie ; dossier patient ouvert pour l'enfant vivant.
        var vivant = new java.util.HashMap<String, Object>(Map.of("sexe", "F", "poids", 2300, "taille", 46.5, "apgar1", 6, "apgar5", 8,
                "allaitementPrecoce", true, "vitamineK", true, "creerDossier", true, "prenom", "Fanta"));
        var survenuLe = java.time.Instant.now().minusSeconds(3600);
        var accouchement = new java.util.HashMap<String, Object>(Map.of("survenuLe", survenuLe.toString(),
                "mode", "VOIE_BASSE", "delivrance", "DIRIGEE", "perteSanguine", 650, "perinee", "DECHIRURE_SIMPLE", "accoucheur", "Sage-femme Koné",
                "enfants", java.util.List.of(vivant, Map.of("sexe", "M", "issue", "MORT_NE_FRAIS", "poids", 1900, "apgar5", 3))));
        envoyer(admin, base + "/accouchement", Map.of("mode", "VOIE_BASSE", "enfants", java.util.List.of()), 400);
        dossier = json.readTree(envoyer(admin, base + "/accouchement", accouchement, 201));
        org.junit.jupiter.api.Assertions.assertEquals("ACCOUCHEE", dossier.get("statut").asText());
        var enfants = dossier.get("accouchement").get("enfants");
        org.junit.jupiter.api.Assertions.assertEquals(2, enfants.size());
        org.junit.jupiter.api.Assertions.assertTrue(enfants.get(1).get("apgar5").isNull());
        long enfantId = enfants.get(0).get("patientId").asLong();
        org.junit.jupiter.api.Assertions.assertTrue(enfants.get(0).get("numeroDossier").asText().startsWith("KY-"));
        org.junit.jupiter.api.Assertions.assertTrue(enfants.get(1).get("patientId").isNull());
        Patient enfant = patients.findById(enfantId).orElseThrow();
        org.junit.jupiter.api.Assertions.assertEquals("Diarra", enfant.getNom());
        org.junit.jupiter.api.Assertions.assertEquals("Femme", enfant.getSexe());
        org.junit.jupiter.api.Assertions.assertEquals(survenuLe.atZone(java.time.ZoneId.of("Africa/Bamako")).toLocalDate(), enfant.getDateNaissance());
        String alertes = dossier.get("alertes").toString();
        org.junit.jupiter.api.Assertions.assertTrue(alertes.contains("Hémorragie"), alertes);
        org.junit.jupiter.api.Assertions.assertTrue(alertes.contains("mort-né"), alertes);
        org.junit.jupiter.api.Assertions.assertTrue(alertes.contains("petit poids"), alertes);
        org.junit.jupiter.api.Assertions.assertTrue(alertes.contains("CPoN 1"), alertes);
        envoyer(admin, base + "/accouchement", accouchement, 409);
        envoyer(admin, base + "/consultations", Map.of("poids", 60), 409);

        // Suites de couches.
        dossier = json.readTree(envoyer(admin, base + "/suites", Map.of("tensionSystolique", 120, "tensionDiastolique", 80,
                "temperature", 37.2, "lochies", "NORMALES", "allaitement", "EXCLUSIF", "planification", "Implant"), 201));
        org.junit.jupiter.api.Assertions.assertEquals(1, dossier.get("suites").size());
        org.junit.jupiter.api.Assertions.assertFalse(dossier.get("alertes").toString().contains("CPoN 1"));
        envoyer(admin, base + "/suites", Map.of("faiteLe", aujourdHui.minusDays(3).toString()), 400);

        // Avant 22 SA, l'issue s'enregistre comme une interruption.
        Patient autre = new Patient();
        autre.setNom("Coulibaly");
        autre.setSexe("Femme");
        autre = patients.save(autre);
        long precoce = json.readTree(envoyer(admin, "/api/maternite/grossesses", Map.of("patientId", autre.getId(),
                "ddr", aujourdHui.minusWeeks(10).toString(), "gestite", 1), 201)).get("id").asLong();
        envoyer(admin, "/api/maternite/grossesses/" + precoce + "/accouchement", Map.of("mode", "VOIE_BASSE",
                "enfants", java.util.List.of(Map.of("sexe", "F"))), 400);
        envoyer(admin, "/api/maternite/grossesses/" + precoce + "/interruption", Map.of("motif", ""), 400);
        dossier = json.readTree(envoyer(admin, "/api/maternite/grossesses/" + precoce + "/interruption",
                Map.of("motif", "Fausse couche spontanée"), 200));
        org.junit.jupiter.api.Assertions.assertEquals("INTERROMPUE", dossier.get("statut").asText());
        mvc.perform(get("/api/maternite/patients/" + mere.getId() + "/grossesses").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].enfantsVivants").value(1));
    }

    @Test
    void materniteDossierObstetricalParEtapesAntecedentsListePagineeEtDossiersFemmeEnfant() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        var aujourdHui = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Bamako"));
        Patient mere = new Patient();
        mere.setNom("Sidibé");
        mere.setPrenom("Kadiatou");
        mere.setSexe("Femme");
        mere.setPhone("76994411");
        mere.setProfession("Commerçante");
        mere.setGroupeSanguin("O-");
        mere = patients.save(mere);
        long grossesse = json.readTree(envoyer(admin, "/api/maternite/grossesses", Map.of("patientId", mere.getId(),
                "ddr", aujourdHui.minusWeeks(39).toString(), "gestite", 2, "parite", 1), 201)).get("id").asLong();
        String fiche = "/api/maternite/grossesses/" + grossesse + "/fiche";

        // Avant toute saisie : proposition reprise de la patiente, rien d'enregistré.
        var vue = json.readTree(mvc.perform(get(fiche).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        org.junit.jupiter.api.Assertions.assertFalse(vue.get("creee").asBoolean());
        org.junit.jupiter.api.Assertions.assertEquals("O", vue.get("fiche").get("groupeSanguin").asText());
        org.junit.jupiter.api.Assertions.assertEquals("NEGATIF", vue.get("fiche").get("rhesus").asText());
        org.junit.jupiter.api.Assertions.assertEquals("Commerçante", vue.get("fiche").get("profession").asText());

        // Étape non validable sans son champ indispensable ; brouillon accepté ; numéro attribué.
        appeler(HttpMethod.PUT, admin, fiche + "?etape=ADMISSION", Map.of("salle", "Salle 2"), 400);
        var entree = java.time.Instant.now().minus(java.time.Duration.ofHours(10));
        vue = json.readTree(appeler(HttpMethod.PUT, admin, fiche + "?etape=ADMISSION", Map.of("salle", "Salle 2", "lit", "4",
                "entreeLe", entree.toString(), "adresseePar", "CSCom de Sabalibougou", "motifReference", "Travail prolongé"), 200));
        String numero = vue.get("fiche").get("numero").asText();
        org.junit.jupiter.api.Assertions.assertTrue(numero.matches("OBS-\\d{4}-00001"), numero);
        org.junit.jupiter.api.Assertions.assertTrue(vue.get("etapes").get(0).get("validee").asBoolean());

        // Identité + procréateur rhésus positif → alerte anti-D ; mesures incohérentes refusées.
        var corps = new java.util.HashMap<String, Object>();
        vue.get("fiche").properties().forEach(e -> corps.put(e.getKey(), json.convertValue(e.getValue(), Object.class)));
        corps.putAll(Map.of("etatMatrimonial", "MARIEE_POLYGAME", "nombreCoepouses", 1, "nationalite", "Malienne", "pereNom", "Sidibé",
                "pereRhesus", "POSITIF", "electrophorese", "as", "rhesus", "NEGATIF"));
        vue = json.readTree(appeler(HttpMethod.PUT, admin, fiche + "?etape=IDENTITE", corps, 200));
        org.junit.jupiter.api.Assertions.assertEquals(numero, vue.get("fiche").get("numero").asText());
        org.junit.jupiter.api.Assertions.assertEquals("AS", vue.get("fiche").get("electrophorese").asText());
        String alertes = vue.get("alertes").toString();
        org.junit.jupiter.api.Assertions.assertTrue(alertes.contains("anti-D"), alertes);
        org.junit.jupiter.api.Assertions.assertTrue(alertes.contains("Trait drépanocytaire"), alertes);
        corps.put("bassinConjugueeExterne", 40);
        appeler(HttpMethod.PUT, admin, fiche, corps, 400);
        corps.put("bassinConjugueeExterne", 17);
        corps.put("bassin", "RETRECI");

        // Chronologie du travail contrôlée, durées calculées, hémorragie et délivre incomplet signalés.
        corps.put("dilatationDebut", entree.plus(java.time.Duration.ofHours(1)).toString());
        corps.put("dilatationFin", entree.toString());
        appeler(HttpMethod.PUT, admin, fiche, corps, 400);
        corps.put("dilatationFin", entree.plus(java.time.Duration.ofHours(7)).toString());
        corps.put("expulsionDebut", entree.plus(java.time.Duration.ofHours(7)).toString());
        corps.put("expulsionFin", entree.plus(java.time.Duration.ofMinutes(7 * 60 + 25)).toString());
        corps.put("delivranceLe", entree.plus(java.time.Duration.ofMinutes(7 * 60 + 40)).toString());
        corps.putAll(Map.of("rupture", "RAM", "liquide", "CLAIR", "typeDelivrance", "ACTIVE", "pertesSang", 700, "placentaIntegre", false,
                "membranesIntegres", true));
        appeler(HttpMethod.PUT, admin, fiche + "?etape=DELIVRANCE", corps, 200);
        vue = json.readTree(appeler(HttpMethod.PUT, admin, fiche + "?etape=TRAVAIL", corps, 200));
        org.junit.jupiter.api.Assertions.assertEquals(360, vue.get("durees").get("dilatationMinutes").asInt());
        org.junit.jupiter.api.Assertions.assertEquals(25, vue.get("durees").get("expulsionMinutes").asInt());
        alertes = vue.get("alertes").toString();
        org.junit.jupiter.api.Assertions.assertTrue(alertes.contains("Hémorragie"), alertes);
        org.junit.jupiter.api.Assertions.assertTrue(alertes.contains("Délivre incomplet"), alertes);
        org.junit.jupiter.api.Assertions.assertTrue(alertes.contains("Bassin rétréci"), alertes);
        appeler(HttpMethod.PUT, admin, fiche + "?etape=ANTECEDENTS", corps, 400);

        // Antécédents obstétricaux de la femme : un accouchement et un avortement, résumé gestité / parité.
        String atcd = "/api/maternite/patients/" + mere.getId() + "/antecedents";
        envoyer(admin, atcd, Map.of("issue", "ACCOUCHEMENT", "annee", 2021), 400);
        envoyer(admin, atcd, Map.of("issue", "ACCOUCHEMENT", "annee", 2021, "mode", "CESARIENNE", "enfantEtat", "VIVANT", "enfantSexe", "F",
                "enfantPoids", 3100), 200);
        var resume = json.readTree(envoyer(admin, atcd, Map.of("issue", "AVORTEMENT_SPONTANE", "annee", 2023, "termeSemaines", 10), 200));
        org.junit.jupiter.api.Assertions.assertEquals(2, resume.get("gestite").asInt());
        org.junit.jupiter.api.Assertions.assertEquals(1, resume.get("parite").asInt());
        org.junit.jupiter.api.Assertions.assertEquals(1, resume.get("cesariennes").asInt());

        // Liste paginée côté serveur, recherche par nom ou téléphone.
        mvc.perform(get("/api/maternite/grossesses").param("recherche", "kadiatou").param("taille", "10").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.lignes[0].id").value(grossesse));
        mvc.perform(get("/api/maternite/grossesses").param("recherche", "76994411").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1));
        mvc.perform(get("/api/maternite/grossesses").param("recherche", "personne-inconnue").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/api/maternite/grossesses").param("filtre", "TERME").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.lignes[?(@.id == " + grossesse + ")]").exists());

        // Dossier de la femme : biologie reprise du dossier obstétrical, antécédents et grossesses.
        mvc.perform(get("/api/maternite/femmes/" + mere.getId()).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.biologie.rhesus").value("−")).andExpect(jsonPath("$.antecedents.gestite").value(2))
                .andExpect(jsonPath("$.grossesses.length()").value(1)).andExpect(jsonPath("$.grossesseEnCours").value(true));

        // Accouchement puis dossier de l'enfant (avec l'examen complémentaire de la fiche).
        var naissance = Map.of("survenuLe", corps.get("expulsionFin"), "mode", "VOIE_BASSE", "delivrance", "DIRIGEE", "perteSanguine", 700,
                "enfants", java.util.List.of(Map.of("sexe", "M", "poids", 2400, "apgar1", 7, "apgar5", 9, "creerDossier", true, "prenom", "Bakary")));
        var dossier = json.readTree(envoyer(admin, "/api/maternite/grossesses/" + grossesse + "/accouchement", naissance, 201));
        long nouveauNe = dossier.get("accouchement").get("enfants").get(0).get("id").asLong();
        long enfantPatient = dossier.get("accouchement").get("enfants").get(0).get("patientId").asLong();
        appeler(HttpMethod.PUT, admin, "/api/maternite/nouveau-nes/" + nouveauNe + "/examen", Map.of("perimetreThoracique", 80), 400);
        appeler(HttpMethod.PUT, admin, "/api/maternite/nouveau-nes/" + nouveauNe + "/examen", Map.of("perimetreThoracique", 31.5,
                "bosseSeroSanguine", true, "lesionsTraumatiques", "Aucune"), 200);
        mvc.perform(get("/api/maternite/enfants/" + nouveauNe).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.mesures.perimetreThoracique").value(31.5)).andExpect(jsonPath("$.numeroDossierObstetrical").value(numero))
                .andExpect(jsonPath("$.pointsAttention[0]").value(org.hamcrest.Matchers.containsString("Petit poids")));
        mvc.perform(get("/api/maternite/patients/" + enfantPatient + "/naissance").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(nouveauNe));
        mvc.perform(get("/api/maternite/femmes/" + mere.getId()).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.enfants.length()").value(1));
    }

    @Test
    void materniteCpnBilansPtmeAccouchementOmsSuitesCponEtPf() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        var aujourdHui = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Bamako"));
        Patient mere = new Patient();
        mere.setNom("Keïta");
        mere.setPrenom("Mariam");
        mere.setSexe("Femme");
        mere = patients.save(mere);

        // Ouverture à 37 SA : antécédents cochés, intervalle intergénésique court, VAT reçues avant la grossesse.
        var ddr = aujourdHui.minusWeeks(37);
        var fiche = new java.util.HashMap<String, Object>(Map.of("patientId", mere.getId(), "ddr", ddr.toString(), "gestite", 2, "parite", 1,
                "enfantsVivants", 1, "antecedentsCoches", java.util.List.of("ASTHME", "CARDIOPATHIE"),
                "dernierAccouchement", ddr.minusMonths(18).toString(), "vatAnterieures", 1, "tailleMere", 148));
        var dossier = json.readTree(envoyer(admin, "/api/maternite/grossesses", fiche, 201));
        long grossesse = dossier.get("id").asLong();
        String base = "/api/maternite/grossesses/" + grossesse;
        String risques = dossier.get("risques").toString();
        for (String r : java.util.List.of("IIG_COURT", "ASTHME", "CARDIOPATHIE", "PETITE_TAILLE")) org.junit.jupiter.api.Assertions.assertTrue(risques.contains(r), risques);
        org.junit.jupiter.api.Assertions.assertEquals(18, dossier.get("intervalleMois").asInt());
        fiche.put("dernierAccouchement", ddr.plusDays(3).toString());
        envoyer(admin, "/api/maternite/grossesses", fiche, 409);
        appeler(HttpMethod.PUT, admin, base, fiche, 400);
        mvc.perform(get("/api/maternite/referentiels").header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.presentations[?(@.code == 'SIEGE_DECOMPLETE')]").exists())
                .andExpect(jsonPath("$.calendrierCpn.length()").value(8));

        // CPN saisie aujourd'hui puis CPN ancienne saisie en retard : elle prend le numéro 1.
        var cpn = new java.util.HashMap<String, Object>(Map.of("faiteLe", aujourdHui.toString(), "plaintes", java.util.List.of("CEPHALEES", "TROUBLES_VISUELS"),
                "hauteurUterine", 26, "bruitsCoeur", 140, "presentation", "SIEGE_DECOMPLETE", "dosePaludisme", 1, "doseTetanos", 2,
                "conseils", java.util.List.of("PLAN_ACCOUCHEMENT", "SIGNES_DANGER"), "antecedents", java.util.List.of("ASTHME", "CARDIOPATHIE", "HTA")));
        cpn.put("conseilsTexte", "Dormir sous moustiquaire, revenir si saignement.");
        dossier = json.readTree(envoyer(admin, base + "/consultations", cpn, 201));
        String alertes = dossier.get("alertes").toString();
        for (String texte : java.util.List.of("moins de 29 cm", "Siège décomplété", "Signes de danger", "1 CPN faite(s) sur 6")) {
            org.junit.jupiter.api.Assertions.assertTrue(alertes.contains(texte), texte + " absent de " + alertes);
        }
        org.junit.jupiter.api.Assertions.assertTrue(dossier.get("risques").toString().contains("HTA"));
        org.junit.jupiter.api.Assertions.assertEquals(2, dossier.get("consultations").get(0).get("conseils").size());
        org.junit.jupiter.api.Assertions.assertEquals("Dormir sous moustiquaire, revenir si saignement.", dossier.get("consultations").get(0).get("conseilsTexte").asText());
        var ancienne = new java.util.HashMap<String, Object>(Map.of("faiteLe", ddr.plusWeeks(12).toString(), "dosePaludisme", 2));
        envoyer(admin, base + "/consultations", ancienne, 400);
        ancienne.remove("dosePaludisme");
        ancienne.put("doseTetanos", 1);
        envoyer(admin, base + "/consultations", ancienne, 400);
        ancienne.put("doseTetanos", 3);
        envoyer(admin, base + "/consultations", ancienne, 400);
        ancienne.remove("doseTetanos");
        ancienne.put("hauteurUterine", 9);
        dossier = json.readTree(envoyer(admin, base + "/consultations", ancienne, 201));
        var premiere = trouver(dossier.get("consultations"), "faiteLe", ddr.plusWeeks(12).toString());
        org.junit.jupiter.api.Assertions.assertEquals(1, premiere.get("numero").asInt());
        org.junit.jupiter.api.Assertions.assertEquals(2, trouver(dossier.get("consultations"), "faiteLe", aujourdHui.toString()).get("numero").asInt());
        org.junit.jupiter.api.Assertions.assertEquals(2, dossier.get("calendrier").get("vatRecues").asInt());

        // Tout reste modifiable : la CPN du jour passe à 37 cm, l'alerte change.
        long cpnDuJour = trouver(dossier.get("consultations"), "faiteLe", aujourdHui.toString()).get("id").asLong();
        cpn.put("hauteurUterine", 37);
        dossier = json.readTree(appeler(HttpMethod.PUT, admin, "/api/maternite/consultations/" + cpnDuJour, cpn, 200));
        alertes = dossier.get("alertes").toString();
        org.junit.jupiter.api.Assertions.assertTrue(alertes.contains("plus de 35 cm"), alertes);
        org.junit.jupiter.api.Assertions.assertFalse(alertes.contains("moins de 29 cm"), alertes);

        // Bilans prénatals : VIH positif → PTME ouvert automatiquement ; rhésus négatif reporté sur le dossier patient.
        envoyer(admin, base + "/examens", Map.of("resultat", "x"), 400);
        dossier = json.readTree(envoyer(admin, base + "/examens", Map.of("code", "VIH", "interpretation", "POSITIF"), 201));
        org.junit.jupiter.api.Assertions.assertEquals("POSITIVE_DEPISTEE", dossier.get("ptme").get("statut").asText());
        org.junit.jupiter.api.Assertions.assertTrue(dossier.get("alertes").toString().contains("Sérologie VIH positive"));
        dossier = json.readTree(envoyer(admin, base + "/examens", Map.of("code", "GROUPE_RHESUS", "resultat", "O-"), 201));
        org.junit.jupiter.api.Assertions.assertTrue(dossier.get("alertes").toString().contains("Rhésus négatif"));
        org.junit.jupiter.api.Assertions.assertEquals("O-", patients.findById(mere.getId()).orElseThrow().getGroupeSanguin());
        long syphilis = trouver(json.readTree(envoyer(admin, base + "/examens", Map.of("code", "SYPHILIS", "interpretation", "POSITIF"), 201))
                .get("examens"), "code", "SYPHILIS").get("id").asLong();
        dossier = json.readTree(appeler(HttpMethod.PUT, admin, "/api/maternite/examens/" + syphilis, Map.of("code", "SYPHILIS", "interpretation", "NEGATIF"), 200));
        org.junit.jupiter.api.Assertions.assertFalse(dossier.get("alertes").toString().contains("Syphilis positive"));
        dossier = json.readTree(appeler(HttpMethod.DELETE, admin, "/api/maternite/examens/" + syphilis, Map.of(), 200));
        org.junit.jupiter.api.Assertions.assertEquals(2, dossier.get("examens").size());
        appeler(HttpMethod.PUT, admin, base + "/ptme", Map.of("statut", "NEGATIVE", "sousArv", true), 400);
        dossier = json.readTree(appeler(HttpMethod.PUT, admin, base + "/ptme", Map.of("statut", "POSITIVE_DEPISTEE", "conseilPreTest", true,
                "sousArv", true, "debutArv", aujourdHui.toString(), "schemaArv", "TDF + 3TC + DTG", "chargeVirale", 40), 200));
        org.junit.jupiter.api.Assertions.assertFalse(dossier.get("alertes").toString().contains("Sérologie VIH positive"));

        // Accouchement avec les paramètres OMS : GATPA, éclampsie, nouveau-né hypotherme exposé au VIH.
        var enfant = new java.util.HashMap<String, Object>(Map.of("sexe", "M", "poids", 3100, "temperature", 35.9, "apgar1", 8, "apgar5", 9,
                "sechage", true, "peauAPeau", true, "vitamineK", true, "bcg", true, "polio0", true));
        var survenu = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS).minusSeconds(3600);
        var accouchement = new java.util.HashMap<String, Object>(Map.of("survenuLe", survenu.toString(), "mode", "VOIE_BASSE",
                "debutTravail", survenu.minusSeconds(8 * 3600).toString(), "liquide", "CLAIR", "partogramme", true, "uterotonique", "OCYTOCINE",
                "tractionCordon", true, "massageUterin", true, "placentaComplet", true, "perteSanguine", 300));
        accouchement.put("complicationsCochees", java.util.List.of("ECLAMPSIE"));
        accouchement.put("sulfateMagnesium", true);
        accouchement.put("enfants", java.util.List.of(enfant));
        dossier = json.readTree(envoyer(admin, base + "/accouchement", accouchement, 201));
        var a = dossier.get("accouchement");
        org.junit.jupiter.api.Assertions.assertTrue(a.get("gatpa").asBoolean());
        org.junit.jupiter.api.Assertions.assertEquals(480, a.get("dureeTravail").asInt());
        org.junit.jupiter.api.Assertions.assertTrue(a.get("enfants").get(0).get("vaccinsNaissance").asBoolean());
        alertes = dossier.get("alertes").toString();
        for (String texte : java.util.List.of("Éclampsie", "hypothermie", "prophylaxie ARV", "toutes les 15 minutes", "CPoN 1")) {
            org.junit.jupiter.api.Assertions.assertTrue(alertes.contains(texte), texte + " absent de " + alertes);
        }
        accouchement.put("perteSanguine", 900);
        dossier = json.readTree(appeler(HttpMethod.PUT, admin, "/api/maternite/accouchements/" + a.get("id").asLong(), accouchement, 200));
        org.junit.jupiter.api.Assertions.assertTrue(dossier.get("accouchement").get("complicationsCochees").toString().contains("HPP"));
        enfant.put("temperature", 36.8);
        dossier = json.readTree(appeler(HttpMethod.PUT, admin, "/api/maternite/nouveau-nes/" + a.get("enfants").get(0).get("id").asLong(), enfant, 200));
        org.junit.jupiter.api.Assertions.assertFalse(dossier.get("alertes").toString().contains("hypothermie"));

        // Suites de couches : uniquement dans les 6 heures, signe de danger signalé.
        envoyer(admin, base + "/surveillances", Map.of("faiteLe", survenu.plusSeconds(7 * 3600).toString()), 400);
        dossier = json.readTree(envoyer(admin, base + "/surveillances", Map.of("faiteLe", survenu.plusSeconds(1800).toString(),
                "tensionSystolique", 170, "tensionDiastolique", 115, "pouls", 96, "globe", "BIEN_FORME", "saignement", "NORMAL"), 201));
        org.junit.jupiter.api.Assertions.assertEquals(30, dossier.get("surveillances").get(0).get("minutesApres").asInt());
        org.junit.jupiter.api.Assertions.assertTrue(dossier.get("alertes").toString().contains("Suites de couches : signe de danger"));
        long surveillance = dossier.get("surveillances").get(0).get("id").asLong();
        dossier = json.readTree(appeler(HttpMethod.PUT, admin, "/api/maternite/surveillances/" + surveillance, Map.of("faiteLe", survenu.plusSeconds(1800).toString(),
                "tensionSystolique", 120, "tensionDiastolique", 80, "globe", "BIEN_FORME"), 200));
        org.junit.jupiter.api.Assertions.assertFalse(dossier.get("alertes").toString().contains("signe de danger"));

        // CPoN puis modification ; PTME : prophylaxie de l'enfant.
        dossier = json.readTree(envoyer(admin, base + "/suites", Map.of("tensionSystolique", 120, "tensionDiastolique", 80, "seins", "NORMAUX",
                "methodePf", "IMPLANT_5_ANS", "cordon", "PROPRE", "temperatureEnfant", 38.2), 201));
        org.junit.jupiter.api.Assertions.assertEquals(1, dossier.get("suites").get(0).get("numero").asInt());
        org.junit.jupiter.api.Assertions.assertTrue(dossier.get("alertes").toString().contains("température anormale de l’enfant"));
        dossier = json.readTree(appeler(HttpMethod.PUT, admin, "/api/maternite/suites/" + dossier.get("suites").get(0).get("id").asLong(),
                Map.of("tensionSystolique", 120, "tensionDiastolique", 80, "temperatureEnfant", 37.0), 200));
        org.junit.jupiter.api.Assertions.assertFalse(dossier.get("alertes").toString().contains("température anormale"));
        dossier = json.readTree(appeler(HttpMethod.PUT, admin, base + "/ptme", Map.of("statut", "POSITIVE_DEPISTEE", "sousArv", true,
                "prophylaxieEnfant", "Névirapine 6 semaines", "debutProphylaxie", aujourdHui.toString(), "alimentation", "ALLAITEMENT_EXCLUSIF"), 200));
        org.junit.jupiter.api.Assertions.assertFalse(dossier.get("alertes").toString().contains("prophylaxie ARV"));
        // La grossesse accouchée reste modifiable.
        fiche.put("dernierAccouchement", ddr.minusMonths(30).toString());
        dossier = json.readTree(appeler(HttpMethod.PUT, admin, base, fiche, 200));
        org.junit.jupiter.api.Assertions.assertEquals("ACCOUCHEE", dossier.get("statut").asText());

        // Planification familiale : rendez-vous calculé, retrait d'implant, rendez-vous dépassé au tableau.
        String pf = "/api/maternite/patients/" + mere.getId() + "/pf";
        envoyer(admin, pf, Map.of("type", "RENOUVELLEMENT"), 400);
        var liste = json.readTree(envoyer(admin, pf, Map.of("type", "PREMIERE", "methode", "INJECTABLE_3_MOIS",
                "faiteLe", aujourdHui.minusDays(100).toString(), "grossesseId", grossesse), 201));
        org.junit.jupiter.api.Assertions.assertEquals(aujourdHui.minusDays(9).toString(), liste.get(0).get("prochainRendezVous").asText());
        mvc.perform(get("/api/maternite/tableau").header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.pf[?(@.patientId == " + mere.getId() + ")].joursDeRetard").value(9));
        liste = json.readTree(envoyer(admin, pf, Map.of("type", "CHANGEMENT", "methode", "IMPLANT_5_ANS"), 201));
        org.junit.jupiter.api.Assertions.assertEquals(aujourdHui.plusYears(5).toString(), liste.get(1).get("retraitPrevu").asText());
        liste = json.readTree(envoyer(admin, "/api/maternite/pf/" + liste.get(1).get("id").asLong() + "/annuler", Map.of("motif", "Erreur de saisie"), 200));
        org.junit.jupiter.api.Assertions.assertFalse(liste.get(1).get("annuleLe").isNull());
        Patient homme = new Patient();
        homme.setNom("Sangaré");
        homme.setSexe("Homme");
        homme = patients.save(homme);
        envoyer(admin, "/api/maternite/patients/" + homme.getId() + "/pf", Map.of("type", "CONSEIL"), 400);
    }

    @Test
    void materniteAdmissionEtPartographeGgta() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        var aujourdHui = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Bamako"));
        Patient mere = new Patient();
        mere.setNom("Diarra");
        mere.setPrenom("Fanta");
        mere.setSexe("Femme");
        mere = patients.save(mere);
        var dossier = json.readTree(envoyer(admin, "/api/maternite/grossesses", Map.of("patientId", mere.getId(),
                "ddr", aujourdHui.minusWeeks(39).toString(), "gestite", 2, "parite", 1, "enfantsVivants", 1, "cesariennes", 1, "tailleMere", 160), 201));
        String base = "/api/maternite/grossesses/" + dossier.get("id").asLong();
        var maintenant = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MINUTES);

        appeler(HttpMethod.POST, admin, base + "/partographe", Map.of("dilatation", 5), 409);
        var admission = new java.util.HashMap<String, Object>(Map.of("admiseLe", maintenant.minusSeconds(8 * 3600).toString(),
                "motif", "Contractions douloureuses", "debutTravail", maintenant.minusSeconds(10 * 3600).toString(), "travailInduit", false,
                "ruptureMembranes", maintenant.minusSeconds(14 * 3600).toString(), "presentation", "CEPHALIQUE_SOMMET",
                "tensionSystolique", 150, "tensionDiastolique", 95, "bruitsCoeur", 140));
        admission.put("contractions", 4);
        admission.put("dernierEnfantMortNe", false);
        admission.put("hemorragie", false);
        admission.put("dilatation", 5);
        appeler(HttpMethod.PUT, admin, base + "/admission", Map.of("admiseLe", maintenant.plusSeconds(3600).toString()), 400);
        dossier = json.readTree(appeler(HttpMethod.PUT, admin, base + "/admission", admission, 200));
        var controles = dossier.get("admission").get("controles").toString();
        org.junit.jupiter.api.Assertions.assertTrue(controles.contains("\"parametre\":\"Césarienne antérieure\",\"valeur\":\"1 césarienne(s)\",\"classe\":\"REFERENCE\""), controles);
        org.junit.jupiter.api.Assertions.assertTrue(controles.contains("\"parametre\":\"TA\",\"valeur\":\"150/95\",\"classe\":\"ALERTE\""), controles);
        org.junit.jupiter.api.Assertions.assertTrue(controles.contains("\"parametre\":\"BCF\",\"valeur\":\"140/min\",\"classe\":\"NORMAL\""), controles);
        String alertes = dossier.get("alertes").toString();
        for (String texte : java.util.List.of("Utérus cicatriciel", "antibioprophylaxie", "Contrôle du travail en retard")) {
            org.junit.jupiter.api.Assertions.assertTrue(alertes.contains(texte), texte + " absent de " + alertes);
        }

        // Partographe : 5 cm depuis 7 h sans progrès (limite 6 h), RCF bas et décubitus dorsal à la dernière colonne.
        envoyer(admin, base + "/partographe", Map.of("faiteLe", maintenant.minusSeconds(7 * 3600).toString(), "dilatation", 5, "rcfBase", 140,
                "accompagnant", true, "posture", "MOBILE"), 201);
        appeler(HttpMethod.POST, admin, base + "/partographe", Map.of("faiteLe", maintenant.minusSeconds(9 * 3600).toString()), 400);
        dossier = json.readTree(envoyer(admin, base + "/partographe", Map.of("faiteLe", maintenant.minusSeconds(60).toString(), "dilatation", 5,
                "rcfBase", 105, "posture", "DECUBITUS_DORSAL", "contractions", 2), 201));
        var colonnes = dossier.get("partographe");
        org.junit.jupiter.api.Assertions.assertEquals(2, colonnes.size());
        org.junit.jupiter.api.Assertions.assertEquals(0, colonnes.get(0).get("alertes").size());
        String derniere = colonnes.get(1).get("alertes").toString();
        for (String texte : java.util.List.of("RCF de base 105", "Décubitus dorsal", "Pas de progrès à 5 cm", "2 contraction(s)")) {
            org.junit.jupiter.api.Assertions.assertTrue(derniere.contains(texte), texte + " absent de " + derniere);
        }
        org.junit.jupiter.api.Assertions.assertTrue(dossier.get("alertes").toString().contains("Partographe"));
        org.junit.jupiter.api.Assertions.assertFalse(dossier.get("alertes").toString().contains("Contrôle du travail en retard"));
        long suivi = colonnes.get(1).get("id").asLong();
        dossier = json.readTree(appeler(HttpMethod.PUT, admin, "/api/maternite/partographe/" + suivi, Map.of("faiteLe", maintenant.minusSeconds(60).toString(),
                "dilatation", 7, "rcfBase", 140, "posture", "MOBILE", "contractions", 4), 200));
        org.junit.jupiter.api.Assertions.assertEquals(0, dossier.get("partographe").get(1).get("alertes").size());
        dossier = json.readTree(appeler(HttpMethod.DELETE, admin, "/api/maternite/partographe/" + suivi, Map.of(), 200));
        org.junit.jupiter.api.Assertions.assertEquals(1, dossier.get("partographe").size());
    }

    @Test
    void reeducationProgrammePlanningSeancesBilansEtCaisse() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        var aujourdHui = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Bamako"));
        Patient patient = new Patient();
        patient.setNom("Coulibaly");
        patient.setPrenom("Seydou");
        patient = patients.save(patient);
        Patient autre = new Patient();
        autre.setNom("Keita");
        autre.setPrenom("Mariam");
        autre = patients.save(autre);

        // Un kinésithérapeute, avec les droits par défaut de son rôle.
        Departement departement = new Departement();
        departement.setNom("Kinésithérapie");
        Long departementId = departements.save(departement).getId();
        Long roleKine = roles.findByNom("KINESITHERAPEUTE").orElseThrow().getId();
        String creation = mvc.perform(multipart(HttpMethod.POST, "/api/admin/utilisateurs/ajouter").header(HttpHeaders.AUTHORIZATION, admin)
                        .param("nom", "Sangaré").param("prenom", "Ibrahim").param("username", "kine")
                        .param("email", "kine@example.test").param("phone", "70000011").param("sexe", "M").param("adresse", "Bamako")
                        .param("specialite", "Kinésithérapie").param("roletypeId", roleKine.toString())
                        .param("departementId", departementId.toString()).param("motDePasse", "test-kine-password")
                        .param("permissions", "[\"ACCUEIL.READ\",\"PATIENTS.READ\",\"PATIENTS.CREATE\",\"DOSSIER.READ\","
                                + "\"REEDUCATION.READ\",\"REEDUCATION.CREATE\",\"REEDUCATION.UPDATE\"]"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        long kineId = json.readTree(creation).get("id").asLong();
        String kine = premiereConnexion("kine@example.test", "test-kine-password");
        mvc.perform(get("/api/reeducation/therapeutes").header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].role").value("KINESITHERAPEUTE")).andExpect(jsonPath("$[0].nom").value("Ibrahim Sangaré"));
        mvc.perform(get("/api/reeducation/references").header(HttpHeaders.AUTHORIZATION, kine)).andExpect(status().isOk())
                .andExpect(jsonPath("$.techniques.length()").value(org.hamcrest.Matchers.greaterThan(10)));

        // Ouverture du programme : 4 séances à 5 000 FCFA, kiné référent.
        envoyer(admin, "/api/reeducation/programmes", Map.of("patientId", patient.getId(), "seancesPrevues", 4), 400);
        envoyer(admin, "/api/reeducation/programmes", Map.of("patientId", patient.getId(), "indication", "Entorse", "seancesPrevues", 0), 400);
        var fiche = new java.util.HashMap<String, Object>(Map.of("patientId", patient.getId(), "specialite", "ORTHOPEDIQUE",
                "indication", "Entorse grave de la cheville droite", "zone", "Cheville droite", "prescripteur", "Dr Traoré",
                "seancesPrevues", 4, "seancesParSemaine", 3, "dureeSeanceMinutes", 45, "tarifSeance", 5000, "therapeuteId", kineId));
        var dossier = json.readTree(envoyer(kine, "/api/reeducation/programmes", fiche, 201));
        long programme = dossier.get("id").asLong();
        String base = "/api/reeducation/programmes/" + programme;
        org.junit.jupiter.api.Assertions.assertEquals("Ibrahim Sangaré", dossier.get("therapeuteNom").asText());
        org.junit.jupiter.api.Assertions.assertEquals(20000, dossier.get("facturation").get("totalPrevu").asLong());
        org.junit.jupiter.api.Assertions.assertTrue(dossier.get("alertes").toString().contains("Bilan initial"));
        org.junit.jupiter.api.Assertions.assertTrue(dossier.get("alertes").toString().contains("Prescription médicale non reçue"));

        // Bilan initial : un seul par programme, au moins une mesure, bornes cliniques.
        envoyer(kine, base + "/bilans", Map.of("type", "INITIAL"), 400);
        envoyer(kine, base + "/bilans", Map.of("type", "INITIAL", "douleur", 11), 400);
        envoyer(kine, base + "/bilans", Map.of("type", "INITIAL", "force", 6), 400);
        dossier = json.readTree(envoyer(kine, base + "/bilans", Map.of("type", "INITIAL", "douleur", 7, "amplitude", 20, "force", 3,
                "perimetreMarche", 50), 201));
        org.junit.jupiter.api.Assertions.assertFalse(dossier.get("alertes").toString().contains("Bilan initial"));
        envoyer(kine, base + "/bilans", Map.of("type", "INITIAL", "douleur", 6), 409);

        // Série : 3 séances à 8 h à partir d'aujourd'hui, tous les jours ; le quota de 4 séances est respecté.
        var tousLesJours = java.util.List.of("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY");
        envoyer(kine, base + "/seances/serie", Map.of("jours", java.util.List.of(), "heure", "08:00"), 400);
        envoyer(kine, base + "/seances/serie", Map.of("jours", tousLesJours, "heure", "08:00", "nombre", 5), 409);
        dossier = json.readTree(envoyer(kine, base + "/seances/serie", Map.of("jours", tousLesJours, "heure", "08:00", "nombre", 3,
                "aPartirDu", aujourdHui.toString()), 201));
        org.junit.jupiter.api.Assertions.assertEquals(3, dossier.get("compteurs").get("planifiees").asInt());
        org.junit.jupiter.api.Assertions.assertEquals(aujourdHui.atTime(8, 0).toString(), dossier.get("seances").get(0).get("debut").asText().substring(0, 16));
        long premiere = dossier.get("seances").get(0).get("id").asLong();
        long deuxieme = dossier.get("seances").get(1).get("id").asLong();
        // Même patient au même moment, puis le kiné déjà pris par un autre patient.
        envoyer(kine, base + "/seances", Map.of("debut", aujourdHui.atTime(8, 30).toString()), 409);
        var autreFiche = new java.util.HashMap<String, Object>(fiche);
        autreFiche.put("patientId", autre.getId());
        autreFiche.put("indication", "Lombalgie chronique");
        long programmeAutre = json.readTree(envoyer(kine, "/api/reeducation/programmes", autreFiche, 201)).get("id").asLong();
        String conflit = envoyer(kine, "/api/reeducation/programmes/" + programmeAutre + "/seances",
                Map.of("debut", aujourdHui.atTime(8, 15).toString()), 409);
        org.junit.jupiter.api.Assertions.assertTrue(conflit.contains("Seydou Coulibaly"));
        envoyer(kine, "/api/reeducation/programmes/" + programmeAutre + "/seances", Map.of("debut", aujourdHui.atTime(8, 45).toString()), 201);
        envoyer(kine, base + "/seances", Map.of("debut", aujourdHui.plusDays(5).atTime(10, 0).toString()), 201);
        envoyer(kine, base + "/seances", Map.of("debut", aujourdHui.plusDays(6).atTime(10, 0).toString()), 409);

        // Séance faite : techniques obligatoires, douleur notée, tarif figé ; une séance de demain ne peut pas être déjà faite.
        envoyer(kine, "/api/reeducation/seances/" + premiere + "/realiser", Map.of("techniques", java.util.List.of()), 400);
        envoyer(kine, "/api/reeducation/seances/" + deuxieme + "/realiser", Map.of("techniques", java.util.List.of("MASSAGE")), 409);
        envoyer(kine, "/api/reeducation/seances/" + deuxieme + "/absence", Map.of(), 409);
        dossier = json.readTree(envoyer(kine, "/api/reeducation/seances/" + premiere + "/realiser", Map.of("techniques",
                java.util.List.of("MOBILISATION", "CRYOTHERAPIE"), "douleurAvant", 7, "douleurApres", 5,
                "observations", "Œdème en baisse", "exercicesDomicile", "Alphabet avec le pied, 3 fois par jour"), 200));
        org.junit.jupiter.api.Assertions.assertEquals("REALISEE", dossier.get("seances").get(0).get("statut").asText());
        org.junit.jupiter.api.Assertions.assertEquals(5000, dossier.get("facturation").get("du").asLong());
        org.junit.jupiter.api.Assertions.assertEquals(5000, dossier.get("facturation").get("reste").asLong());
        org.junit.jupiter.api.Assertions.assertTrue(dossier.get("alertes").toString().contains("Reste à payer : 5 000 FCFA"));
        envoyer(kine, "/api/reeducation/seances/" + premiere + "/realiser", Map.of("techniques", java.util.List.of("MASSAGE")), 409);

        // Caisse : le kiné n'encaisse pas ; avance permise jusqu'au total prévu, référence idempotente, Mobile Money tracé.
        String reference = java.util.UUID.randomUUID().toString();
        envoyer(kine, base + "/paiements", Map.of("montant", 5000, "mode", "ESPECES", "reference", reference), 403);
        envoyer(admin, base + "/paiements", Map.of("montant", 25000, "mode", "ESPECES", "reference", reference), 409);
        envoyer(admin, base + "/paiements", Map.of("montant", 5000, "mode", "MOBILE_MONEY", "reference", reference), 400);
        dossier = json.readTree(envoyer(admin, base + "/paiements", Map.of("montant", 10000, "mode", "ESPECES", "reference", reference), 200));
        dossier = json.readTree(envoyer(admin, base + "/paiements", Map.of("montant", 10000, "mode", "ESPECES", "reference", reference), 200));
        org.junit.jupiter.api.Assertions.assertEquals(10000, dossier.get("facturation").get("encaisse").asLong());
        org.junit.jupiter.api.Assertions.assertEquals(0, dossier.get("facturation").get("reste").asLong());
        org.junit.jupiter.api.Assertions.assertEquals(5000, dossier.get("facturation").get("avance").asLong());
        org.junit.jupiter.api.Assertions.assertEquals(10000, dossier.get("facturation").get("encaissable").asLong());
        mvc.perform(get("/api/tableau-de-bord/caisse/total").header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$").value(org.hamcrest.Matchers.greaterThanOrEqualTo(10000.0)));

        // Annuler une séance faite : motif exigé ; ce qui a été payé reste en avance.
        envoyer(kine, "/api/reeducation/seances/" + premiere + "/annuler", Map.of(), 400);
        dossier = json.readTree(envoyer(kine, "/api/reeducation/seances/" + premiere + "/annuler", Map.of("motif", "Mauvais patient"), 200));
        org.junit.jupiter.api.Assertions.assertEquals(0, dossier.get("facturation").get("du").asLong());
        org.junit.jupiter.api.Assertions.assertEquals(10000, dossier.get("facturation").get("avance").asLong());

        // Déplacer une séance planifiée, la noter absente seulement une fois passée.
        dossier = json.readTree(envoyer(kine, "/api/reeducation/seances/" + deuxieme + "/deplacer",
                Map.of("debut", aujourdHui.atTime(11, 0).toString()), 200));
        envoyer(kine, "/api/reeducation/seances/" + deuxieme + "/absence", Map.of("motif", "Pas venu"), 200);

        // Lecture : tableau, planning du jour, recherche, programmes du patient.
        mvc.perform(get("/api/reeducation/tableau").header(HttpHeaders.AUTHORIZATION, kine)).andExpect(status().isOk())
                .andExpect(jsonPath("$.indicateurs.programmesEnCours").value(org.hamcrest.Matchers.greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.aujourdhui.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(3)));
        mvc.perform(get("/api/reeducation/planning").param("jour", aujourdHui.toString()).param("therapeute", String.valueOf(kineId))
                .header(HttpHeaders.AUTHORIZATION, kine)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].patient.nom").value("Seydou Coulibaly"));
        mvc.perform(get("/api/reeducation/programmes").param("q", "lombalgie").header(HttpHeaders.AUTHORIZATION, kine))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.contenu[0].patient.nom").value("Mariam Keita"));
        mvc.perform(get("/api/reeducation/patients/" + patient.getId() + "/programmes").header(HttpHeaders.AUTHORIZATION, kine))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));

        // Modification : pas moins de séances que celles déjà planifiées ou faites.
        var modif = new java.util.HashMap<String, Object>(fiche);
        modif.put("seancesPrevues", 1);
        mvc.perform(put(base).header(HttpHeaders.AUTHORIZATION, kine).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(modif))).andExpect(status().isConflict());
        modif.put("seancesPrevues", 10);
        modif.put("prescriptionRecue", true);
        mvc.perform(put(base).header(HttpHeaders.AUTHORIZATION, kine).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(modif))).andExpect(status().isOk())
                .andExpect(jsonPath("$.compteurs.prevues").value(10)).andExpect(jsonPath("$.prescriptionRecue").value(true));

        // Clôture : abandon sans motif refusé ; fin du programme, les séances à venir sont annulées.
        envoyer(kine, base + "/statut", Map.of("statut", "ABANDONNE"), 400);
        envoyer(kine, base + "/statut", Map.of("statut", "TERMINE", "conclusion", "Reprise de la marche sans douleur"), 400);
        envoyer(kine, base + "/sortie", Map.of("motif", "OBJECTIFS_ATTEINTS", "etat", "GUERI", "conclusion", "Reprise de la marche"), 409);
        dossier = json.readTree(envoyer(kine, base + "/sortie", Map.of("motif", "ORIENTATION", "etat", "STATIONNAIRE",
                "orientation", "Chirurgien orthopédiste"), 200));
        org.junit.jupiter.api.Assertions.assertEquals("TERMINE", dossier.get("statut").asText());
        org.junit.jupiter.api.Assertions.assertEquals(0, dossier.get("compteurs").get("planifiees").asInt());
        org.junit.jupiter.api.Assertions.assertEquals(aujourdHui.toString(), dossier.get("dateFin").asText());
        envoyer(kine, base + "/seances", Map.of("debut", aujourdHui.plusDays(9).atTime(10, 0).toString()), 409);

        // Forfait : montant exigé, dû en entier dès l'ouverture.
        var forfait = new java.util.HashMap<String, Object>(fiche);
        forfait.put("facturation", "FORFAIT");
        envoyer(admin, "/api/reeducation/programmes", forfait, 400);
        forfait.put("montantForfait", 50000);
        dossier = json.readTree(envoyer(admin, "/api/reeducation/programmes", forfait, 201));
        org.junit.jupiter.api.Assertions.assertEquals(50000, dossier.get("facturation").get("du").asLong());
        org.junit.jupiter.api.Assertions.assertEquals(50000, dossier.get("facturation").get("encaissable").asLong());
    }

    @Test
    void kinesitherapiePrescriptionBilanCifObjectifsEtSortie() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        var aujourdHui = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Bamako"));
        Patient patient = new Patient();
        patient.setNom("Diarra");
        patient.setPrenom("Fatoumata");
        patient = patients.save(patient);

        // 1. Le médecin prescrit : diagnostic CIM-10 vérifié, indication obligatoire.
        envoyer(admin, "/api/reeducation/prescriptions", Map.of("patientId", patient.getId(), "indication", "AVC"
                , "diagnosticCode", "ZZZ"), 400);
        envoyer(admin, "/api/reeducation/prescriptions", Map.of("patientId", patient.getId()), 400);
        var prescription = json.readTree(envoyer(admin, "/api/reeducation/prescriptions", Map.of("patientId", patient.getId(),
                "specialite", "NEUROLOGIQUE", "diagnosticCode", "i63.9", "indication", "Hémiplégie droite après AVC ischémique",
                "cote", "DROIT", "seances", 20, "seancesParSemaine", 3, "techniques", java.util.List.of("REEDUCATION_MARCHE", "EQUILIBRE"),
                "precautions", "TA à contrôler avant chaque séance", "priorite", "PRIORITAIRE"), 201));
        long prescriptionId = prescription.get("id").asLong();
        org.junit.jupiter.api.Assertions.assertEquals("I63.9", prescription.get("diagnosticCode").asText());
        org.junit.jupiter.api.Assertions.assertEquals("EN_ATTENTE", prescription.get("statut").asText());
        mvc.perform(get("/api/reeducation/prescriptions").header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.enAttente[0].id").value((int) prescriptionId))
                .andExpect(jsonPath("$.enAttente[0].priorite").value("PRIORITAIRE"));

        // 2. Le centre l'accueille : le programme s'ouvre pré-rempli ; une seconde fois est refusé.
        var dossier = json.readTree(envoyer(admin, "/api/reeducation/prescriptions/" + prescriptionId + "/accueillir",
                Map.of("tarifSeance", 4000), 201));
        long programme = dossier.get("id").asLong();
        String base = "/api/reeducation/programmes/" + programme;
        org.junit.jupiter.api.Assertions.assertEquals("I63.9", dossier.get("diagnosticCode").asText());
        org.junit.jupiter.api.Assertions.assertEquals(20, dossier.get("compteurs").get("prevues").asInt());
        org.junit.jupiter.api.Assertions.assertTrue(dossier.get("prescriptionRecue").asBoolean());
        org.junit.jupiter.api.Assertions.assertEquals(prescriptionId, dossier.get("prescriptionId").asLong());
        org.junit.jupiter.api.Assertions.assertEquals("TA à contrôler avant chaque séance", dossier.get("precautions").asText());
        envoyer(admin, "/api/reeducation/prescriptions/" + prescriptionId + "/accueillir", Map.of(), 409);
        envoyer(admin, "/api/reeducation/prescriptions/" + prescriptionId + "/refuser", Map.of("motif", "x"), 409);

        // 3. Référentiel : CIF (ensemble réadaptation de l'OMS) et échelles.
        var references = json.readTree(mvc.perform(get("/api/reeducation/references").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        long readaptation = 0;
        for (var c : references.get("cif")) if (c.get("readaptation").asBoolean()) readaptation++;
        org.junit.jupiter.api.Assertions.assertEquals(30, readaptation);
        org.junit.jupiter.api.Assertions.assertEquals(10, references.get("itemsBarthel").size());

        // 4. Bilan initial : valeurs contrôlées, Barthel calculé, cotations CIF.
        var barthelInitial = new java.util.HashMap<String, Object>(Map.of("BARTHEL.ALIMENTATION", 5, "BARTHEL.BAIN", 0, "BARTHEL.TOILETTE", 0,
                "BARTHEL.HABILLAGE", 5, "BARTHEL.SELLES", 10, "BARTHEL.URINES", 10, "BARTHEL.WC", 5, "BARTHEL.TRANSFERTS", 5,
                "BARTHEL.DEPLACEMENTS", 0, "BARTHEL.ESCALIERS", 0));
        var mesures = new java.util.HashMap<String, Object>(barthelInitial);
        mesures.putAll(Map.of("EVA", 6, "TUG", 32.5, "MRC.QUADRICEPS.D", 2, "RANKIN", 4));
        var invalide = new java.util.HashMap<String, Object>(mesures);
        invalide.put("BARTHEL.BAIN", 3);
        envoyer(admin, base + "/bilans", Map.of("type", "INITIAL", "mesures", invalide), 400);
        envoyer(admin, base + "/bilans", Map.of("type", "INITIAL", "mesures", Map.of("INCONNUE", 1)), 400);
        envoyer(admin, base + "/bilans", Map.of("type", "INITIAL", "cotations", java.util.List.of(Map.of("code", "d450", "qualificatif", 5))), 400);
        var cotations = java.util.List.of(Map.of("code", "d450", "qualificatif", 3), Map.of("code", "b730", "qualificatif", 3),
                Map.of("code", "e120", "qualificatif", 2, "facilitateur", true));
        dossier = json.readTree(envoyer(admin, base + "/bilans", Map.of("type", "INITIAL", "mesures", mesures, "cotations", cotations,
                "synthese", "Hémiparésie droite, marche impossible sans aide", "attentesPatient", "Retourner au marché seule"), 201));
        var bilan = dossier.get("bilans").get(0);
        long bilanInitial = bilan.get("id").asLong();
        org.junit.jupiter.api.Assertions.assertEquals(40, bilan.get("barthel").asInt());
        org.junit.jupiter.api.Assertions.assertEquals(40, bilan.get("autonomie").asInt());
        org.junit.jupiter.api.Assertions.assertEquals(6, bilan.get("douleur").asInt());
        org.junit.jupiter.api.Assertions.assertEquals(3, bilan.get("cotations").size());
        envoyer(admin, base + "/bilans", Map.of("type", "INITIAL", "mesures", Map.of("EVA", 5)), 409);
        // Correction du bilan initial.
        mesures.put("EVA", 7);
        dossier = json.readTree(appeler(HttpMethod.PUT, admin, "/api/reeducation/bilans/" + bilanInitial, Map.of("mesures", mesures,
                "cotations", cotations, "synthese", "Hémiparésie droite"), 200));
        org.junit.jupiter.api.Assertions.assertEquals(7, dossier.get("bilans").get(0).get("douleur").asInt());

        // 5. Objectifs mesurables liés à la CIF, évalués sur l'échelle GAS.
        envoyer(admin, base + "/objectifs", Map.of("libelle", "Marcher", "codeCif", "d450", "qualificatifInitial", 2,
                "qualificatifCible", 3), 400);
        dossier = json.readTree(envoyer(admin, base + "/objectifs", Map.of("libelle", "Marcher 50 m avec une canne sans aide humaine",
                "codeCif", "d450", "qualificatifInitial", 3, "qualificatifCible", 1, "horizon", "MOYEN_TERME",
                "echeance", aujourdHui.plusWeeks(6).toString()), 201));
        dossier = json.readTree(envoyer(admin, base + "/objectifs", Map.of("libelle", "S'habiller seule le haut du corps",
                "codeCif", "d540", "qualificatifInitial", 3, "qualificatifCible", 1), 201));
        long objectif1 = dossier.get("objectifsSuivis").get(0).get("id").asLong();
        long objectif2 = dossier.get("objectifsSuivis").get(1).get("id").asLong();

        // 6. Sortie normale refusée sans bilan final ni objectifs évalués.
        var sortie = Map.of("motif", "OBJECTIFS_ATTEINTS", "etat", "AMELIORE", "conclusion", "Marche avec canne, autonome pour la toilette",
                "programmeDomicile", "Marche 20 minutes deux fois par jour", "recommandations", "Contrôle chez le neurologue à 3 mois");
        org.junit.jupiter.api.Assertions.assertTrue(envoyer(admin, base + "/sortie", sortie, 409).contains("bilan final"));

        var barthelFinal = new java.util.HashMap<String, Object>(barthelInitial);
        barthelFinal.putAll(Map.of("BARTHEL.BAIN", 5, "BARTHEL.HABILLAGE", 10, "BARTHEL.TRANSFERTS", 15, "BARTHEL.DEPLACEMENTS", 10,
                "BARTHEL.ESCALIERS", 5, "BARTHEL.TOILETTE", 5));
        var mesuresFinales = new java.util.HashMap<String, Object>(barthelFinal);
        mesuresFinales.putAll(Map.of("EVA", 2, "TUG", 14.0, "MRC.QUADRICEPS.D", 4, "RANKIN", 3));
        dossier = json.readTree(envoyer(admin, base + "/bilans", Map.of("type", "FINAL", "mesures", mesuresFinales, "cotations",
                java.util.List.of(Map.of("code", "d450", "qualificatif", 1), Map.of("code", "b730", "qualificatif", 2),
                        Map.of("code", "e120", "qualificatif", 3, "facilitateur", true))), 201));
        var evolution = dossier.get("evolution");
        org.junit.jupiter.api.Assertions.assertEquals(40, evolution.get("barthelInitial").asInt());
        org.junit.jupiter.api.Assertions.assertEquals(80, evolution.get("barthelActuel").asInt());
        org.junit.jupiter.api.Assertions.assertEquals(7, evolution.get("douleurInitiale").asInt());
        org.junit.jupiter.api.Assertions.assertEquals(2, evolution.get("douleurActuelle").asInt());
        var tug = trouver(evolution.get("mesures"), "code", "TUG");
        org.junit.jupiter.api.Assertions.assertEquals("PROGRES", tug.get("tendance").asText());
        org.junit.jupiter.api.Assertions.assertTrue(tug.get("aRisque").asBoolean());
        org.junit.jupiter.api.Assertions.assertEquals("PROGRES", trouver(evolution.get("cif"), "code", "d450").get("tendance").asText());
        org.junit.jupiter.api.Assertions.assertEquals("PROGRES", trouver(evolution.get("cif"), "code", "e120").get("tendance").asText());

        org.junit.jupiter.api.Assertions.assertTrue(envoyer(admin, base + "/sortie", sortie, 409).contains("objectif"));
        envoyer(admin, "/api/reeducation/objectifs/" + objectif1 + "/evaluer", Map.of("gas", 3), 400);
        envoyer(admin, "/api/reeducation/objectifs/" + objectif1 + "/evaluer", Map.of("gas", 1, "qualificatifAtteint", 1), 200);
        dossier = json.readTree(envoyer(admin, "/api/reeducation/objectifs/" + objectif2 + "/evaluer", Map.of("gas", -1), 200));
        var objectifs = dossier.get("evolution").get("objectifs");
        org.junit.jupiter.api.Assertions.assertEquals(1, objectifs.get("atteints").asInt());
        org.junit.jupiter.api.Assertions.assertEquals(1, objectifs.get("partiels").asInt());
        org.junit.jupiter.api.Assertions.assertEquals(50, objectifs.get("scoreT").asInt());

        // 7. Sortie : programme terminé, compte rendu complet ; le pilotage compte le programme.
        dossier = json.readTree(envoyer(admin, base + "/sortie", sortie, 200));
        org.junit.jupiter.api.Assertions.assertEquals("TERMINE", dossier.get("statut").asText());
        org.junit.jupiter.api.Assertions.assertEquals("Amélioré", dossier.get("sortie").get("etatLibelle").asText());
        org.junit.jupiter.api.Assertions.assertEquals("Marche 20 minutes deux fois par jour", dossier.get("sortie").get("programmeDomicile").asText());
        envoyer(admin, base + "/objectifs", Map.of("libelle", "Courir"), 409);
        appeler(HttpMethod.PUT, admin, "/api/reeducation/bilans/" + bilanInitial, Map.of("mesures", Map.of("EVA", 1)), 409);
        mvc.perform(get("/api/reeducation/pilotage").header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.programmesClos").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.gainBarthelMoyen").isNumber())
                .andExpect(jsonPath("$.tauxObjectifsAtteints").isNumber());

        // Refus d'une prescription : motif obligatoire.
        long autre = json.readTree(envoyer(admin, "/api/reeducation/prescriptions", Map.of("patientId", patient.getId(),
                "indication", "Lombalgie", "diagnosticCode", "M54.5"), 201)).get("id").asLong();
        envoyer(admin, "/api/reeducation/prescriptions/" + autre + "/refuser", Map.of(), 400);
        org.junit.jupiter.api.Assertions.assertEquals("REFUSEE", json.readTree(envoyer(admin, "/api/reeducation/prescriptions/" + autre
                + "/refuser", Map.of("motif", "Pas de place avant un mois"), 200)).get("statut").asText());
    }

    @Test
    void laboratoireCatalogueNormesCalculsEtCompteRendu() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        var catalogue = json.readTree(mvc.perform(get("/api/laboratoire/catalogue").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        org.junit.jupiter.api.Assertions.assertTrue(catalogue.get("examens").size() >= 30);
        org.junit.jupiter.api.Assertions.assertTrue(trouver(catalogue.get("examens"), "code", "NFS").get("typeId").isNull());

        // Import de trois examens du catalogue de référence ; un second import du même examen est refusé.
        // La créatinine peut déjà avoir été importée par le test des bilans (base partagée entre les tests).
        var creaDeja = trouver(catalogue.get("examens"), "code", "CREA").get("typeId");
        var choixImport = new java.util.ArrayList<Map<String, Object>>(java.util.List.of(
                Map.of("code", "NFS", "prix", 3000), Map.of("code", "TDR_PALU", "prix", 1500)));
        if (creaDeja.isNull()) choixImport.add(Map.of("code", "CREA", "prix", 2500));
        var types = json.readTree(envoyer(admin, "/api/laboratoire/catalogue/importer", Map.of("examens", choixImport), 201));
        int nfs = trouver(types, "codeCatalogue", "NFS").get("id").asInt();
        int crea = creaDeja.isNull() ? trouver(types, "codeCatalogue", "CREA").get("id").asInt() : creaDeja.asInt();
        int tdr = trouver(types, "codeCatalogue", "TDR_PALU").get("id").asInt();
        org.junit.jupiter.api.Assertions.assertEquals("Hématologie", trouver(types, "codeCatalogue", "NFS").get("discipline").asText());
        envoyer(admin, "/api/laboratoire/catalogue/importer", Map.of("examens", java.util.List.of(Map.of("code", "NFS", "prix", 3000))), 409);
        envoyer(admin, "/api/laboratoire/catalogue/importer", Map.of("examens", java.util.List.of(Map.of("code", "INCONNU", "prix", 3000))), 404);

        Patient patiente = new Patient();
        patiente.setNom("Coulibaly");
        patiente.setPrenom("Fatoumata");
        patiente.setSexe("Femme");
        patiente.setPhone("70009988");
        patiente.setDateNaissance(java.time.LocalDate.now().minusYears(30).minusDays(10));
        patiente.setRoleType(roles.findByNom("PATIENT").orElseThrow());
        patiente.setEmail("patiente-labo@example.test");
        patiente.setPassword(motsDePasse.encode("test-patiente-labo"));
        patiente = patients.save(patiente);
        MotifConsultation motif = new MotifConsultation();
        motif.setNom("Bilan biologique");
        motif.setPrix(2000);
        motif = motifs.save(motif);
        int premiere = consultationLabo(admin, patiente, motif);

        // NFS : la norme « Femme » est choisie automatiquement, les indices et valeurs absolues sont calculés.
        String demandeNfs = demandeLabo(admin, premiere, nfs);
        var contexte = json.readTree(mvc.perform(get(demandeNfs + "/contexte").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        org.junit.jupiter.api.Assertions.assertTrue(contexte.get("profil").asText().startsWith("Femme · 30 ans"));
        org.junit.jupiter.api.Assertions.assertEquals("Femme", trouver(contexte.get("normes"), "code", "HB").get("contexte").asText());
        var valeurs = Map.of("GB", "8", "GR", "4.5", "HB", "12.5", "HT", "30", "PLQ", "250", "NEUT_P", "60", "LYMPH_P", "30",
                "MONO_P", "6", "EOS_P", "3", "BASO_P", "1");
        var saisie = json.readTree(envoyer(admin, demandeNfs + "/saisir", Map.of("mesures", mesuresLabo(contexte, valeurs)), 200));
        var mesures = saisie.get("mesures");
        org.junit.jupiter.api.Assertions.assertEquals(18, mesures.size());
        org.junit.jupiter.api.Assertions.assertEquals("DANS_REFERENCE", mesureLabo(mesures, "HB").get("classement").asText());
        org.junit.jupiter.api.Assertions.assertEquals("66.7", mesureLabo(mesures, "VGM").get("valeur").asText());
        org.junit.jupiter.api.Assertions.assertEquals("BAS", mesureLabo(mesures, "VGM").get("classement").asText());
        org.junit.jupiter.api.Assertions.assertEquals("4.80", mesureLabo(mesures, "NEUT").get("valeur").asText());
        org.junit.jupiter.api.Assertions.assertEquals("Valeur calculée", mesureLabo(mesures, "CCMH").get("commentaire").asText());
        // L'administration ne publie pas un résultat : il faut un laborantin habilité.
        envoyer(admin, demandeNfs + "/valider", Map.of("saisiLe", saisie.get("saisiLe").asText()), 403);
        envoyer(biologiste(), demandeNfs + "/valider", Map.of("saisiLe", saisie.get("saisiLe").asText()), 200);

        // Créatinine : DFG CKD-EPI 2021 calculé selon l'âge et le sexe.
        String demandeCrea = demandeLabo(admin, premiere, crea);
        contexte = json.readTree(mvc.perform(get(demandeCrea + "/contexte").header(HttpHeaders.AUTHORIZATION, admin))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        saisie = json.readTree(envoyer(admin, demandeCrea + "/saisir", Map.of("mesures", mesuresLabo(contexte, Map.of("CREA", "70"))), 200));
        int dfg = mesureLabo(saisie.get("mesures"), "DFG").get("valeur").asInt();
        org.junit.jupiter.api.Assertions.assertTrue(dfg >= 100 && dfg <= 106, "DFG " + dfg);
        envoyer(biologiste(), demandeCrea + "/valider", Map.of("saisiLe", saisie.get("saisiLe").asText()), 200);

        // TDR : réponse prise dans la liste fermée, quelle que soit la casse ; une réponse hors liste est refusée.
        String demandeTdr = demandeLabo(admin, premiere, tdr);
        contexte = json.readTree(mvc.perform(get(demandeTdr + "/contexte").header(HttpHeaders.AUTHORIZATION, admin))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        envoyer(admin, demandeTdr + "/saisir", Map.of("mesures", mesuresLabo(contexte, Map.of("TDR_PALU", "peut-être"))), 400);
        saisie = json.readTree(envoyer(admin, demandeTdr + "/saisir", Map.of("mesures", mesuresLabo(contexte, Map.of("TDR_PALU", "positif"))), 200));
        org.junit.jupiter.api.Assertions.assertEquals("Positif", saisie.get("mesures").get(0).get("valeur").asText());
        org.junit.jupiter.api.Assertions.assertEquals("HORS_REFERENCE", saisie.get("mesures").get(0).get("classement").asText());
        envoyer(biologiste(), demandeTdr + "/valider", Map.of("saisiLe", saisie.get("saisiLe").asText()), 200);

        var compteRendu = json.readTree(mvc.perform(get("/api/laboratoire/comptes-rendus/" + premiere).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        org.junit.jupiter.api.Assertions.assertTrue(compteRendu.get("complet").asBoolean());
        org.junit.jupiter.api.Assertions.assertEquals("Femme", compteRendu.get("patient").get("sexe").asText());
        org.junit.jupiter.api.Assertions.assertEquals("Hématologie", compteRendu.get("sections").get(0).get("discipline").asText());
        org.junit.jupiter.api.Assertions.assertEquals("Biochimie", compteRendu.get("sections").get(1).get("discipline").asText());
        org.junit.jupiter.api.Assertions.assertEquals("Parasitologie", compteRendu.get("sections").get(2).get("discipline").asText());

        // Seconde demande : la créatinine précédente apparaît en antériorité, la variation de 100 % dépasse le delta de 30 %.
        int seconde = consultationLabo(admin, patiente, motif);
        String demandeCrea2 = demandeLabo(admin, seconde, crea);
        contexte = json.readTree(mvc.perform(get(demandeCrea2 + "/contexte").header(HttpHeaders.AUTHORIZATION, admin))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        org.junit.jupiter.api.Assertions.assertEquals("70", trouver(contexte.get("anteriorites"), "code", "CREA").get("valeur").asText());
        saisie = json.readTree(envoyer(admin, demandeCrea2 + "/saisir", Map.of("mesures", mesuresLabo(contexte, Map.of("CREA", "140"))), 200));
        envoyer(biologiste(), demandeCrea2 + "/valider", Map.of("saisiLe", saisie.get("saisiLe").asText()), 200);
        compteRendu = json.readTree(mvc.perform(get("/api/laboratoire/comptes-rendus/" + seconde).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        var ligne = compteRendu.get("sections").get(0).get("examens").get(0).get("lignes").get(0);
        org.junit.jupiter.api.Assertions.assertEquals("70", ligne.get("anteriorite").get("valeur").asText());
        org.junit.jupiter.api.Assertions.assertEquals(100, ligne.get("variation").asInt());
        org.junit.jupiter.api.Assertions.assertTrue(ligne.get("variationImportante").asBoolean());

        // Impression en lot : les deux demandes validées du jour sont listées, puis tracées comme imprimées.
        var aImprimer = json.readTree(mvc.perform(get("/api/laboratoire/comptes-rendus").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        var ligneLot = trouver(aImprimer, "consultationId", String.valueOf(seconde));
        org.junit.jupiter.api.Assertions.assertTrue(ligneLot.get("imprimeLe").isNull());
        org.junit.jupiter.api.Assertions.assertTrue(ligneLot.get("regle").asBoolean());
        org.junit.jupiter.api.Assertions.assertFalse(trouver(aImprimer, "consultationId", String.valueOf(premiere)).isMissingNode());
        mvc.perform(post("/api/laboratoire/comptes-rendus/impressions").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("consultationIds", java.util.List.of(premiere, seconde)))))
                .andExpect(status().isNoContent());
        aImprimer = json.readTree(mvc.perform(get("/api/laboratoire/comptes-rendus").header(HttpHeaders.AUTHORIZATION, admin))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        org.junit.jupiter.api.Assertions.assertFalse(trouver(aImprimer, "consultationId", String.valueOf(seconde)).get("imprimeLe").isNull());
    }

    @Test
    void laboratoireBilansUrgenceDelaisEtEtiquettes() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        var catalogue = json.readTree(mvc.perform(get("/api/laboratoire/catalogue").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        var aImporter = new java.util.ArrayList<Map<String, Object>>();
        for (String code : java.util.List.of("GLY", "UREE", "IONO", "BU", "CREA")) {
            if (trouver(catalogue.get("examens"), "code", code).get("typeId").isNull()) aImporter.add(Map.of("code", code, "prix", 2000));
        }
        if (!aImporter.isEmpty()) envoyer(admin, "/api/laboratoire/catalogue/importer", Map.of("examens", aImporter), 201);
        catalogue = json.readTree(mvc.perform(get("/api/laboratoire/catalogue").header(HttpHeaders.AUTHORIZATION, admin))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        int gly = trouver(catalogue.get("examens"), "code", "GLY").get("typeId").asInt();
        int uree = trouver(catalogue.get("examens"), "code", "UREE").get("typeId").asInt();
        int crea = trouver(catalogue.get("examens"), "code", "CREA").get("typeId").asInt();
        var typeGly = typesAnalyses.findById(gly).orElseThrow();
        org.junit.jupiter.api.Assertions.assertEquals(240, typeGly.getDelaiRoutine());
        org.junit.jupiter.api.Assertions.assertEquals(30, typeGly.getDelaiUrgence());

        // Bilans proposés : un bilan incomplet est refusé, le bilan rénal est importé une seule fois.
        var suggestions = json.readTree(mvc.perform(get("/api/laboratoire/bilans/suggestions").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        org.junit.jupiter.api.Assertions.assertTrue(trouver(suggestions, "code", "PREOP").get("codesManquants").toString().contains("TP"));
        envoyer(admin, "/api/laboratoire/bilans/suggestions/PREOP", Map.of(), 409);
        var renal = json.readTree(envoyer(admin, "/api/laboratoire/bilans/suggestions/RENAL", Map.of(), 201));
        org.junit.jupiter.api.Assertions.assertEquals(4, renal.get("examens").size());
        org.junit.jupiter.api.Assertions.assertEquals(8000, renal.get("total").asLong());
        envoyer(admin, "/api/laboratoire/bilans/suggestions/RENAL", Map.of(), 409);
        envoyer(admin, "/api/laboratoire/bilans", Map.of("nom", "Bilan métabolique", "typeIds", java.util.List.of(gly, uree)), 201);
        envoyer(admin, "/api/laboratoire/bilans", Map.of("nom", "bilan MÉTABOLIQUE", "typeIds", java.util.List.of(gly, uree)), 409);
        envoyer(admin, "/api/laboratoire/bilans", Map.of("nom", "Bilan seul", "typeIds", java.util.List.of(gly)), 400);

        Patient patient = new Patient();
        patient.setNom("Keïta");
        patient.setPrenom("Moussa");
        patient.setSexe("Homme");
        patient.setPhone("70009977");
        patient.setDateNaissance(java.time.LocalDate.now().minusYears(55));
        patient.setRoleType(roles.findByNom("PATIENT").orElseThrow());
        patient.setEmail("patient-bilan@example.test");
        patient.setPassword(motsDePasse.encode("test-patient-bilan"));
        patient = patients.save(patient);
        MotifConsultation motif = new MotifConsultation();
        motif.setNom("Urgence néphrologie");
        motif.setPrix(2000);
        motif = motifs.save(motif);
        int consultation = consultationLabo(admin, patient, motif);

        // Prescription du bilan rénal + glycémie en urgence : 5 demandes, délai cible de l'urgence figé.
        var prescription = json.readTree(envoyer(admin, "/api/laboratoire/demandes/lot", Map.of("consultationId", consultation,
                "bilanId", renal.get("id").asLong(), "typeIds", java.util.List.of(gly, crea), "priorite", "URGENT",
                "renseignements", "Oligurie depuis 48 h"), 201));
        var creees = prescription.get("creees");
        org.junit.jupiter.api.Assertions.assertEquals(5, creees.size());
        org.junit.jupiter.api.Assertions.assertEquals(0, prescription.get("ignorees").size());
        var demandeCrea = trouver(creees, "typeId", String.valueOf(crea));
        org.junit.jupiter.api.Assertions.assertEquals("URGENT", demandeCrea.get("priorite").asText());
        org.junit.jupiter.api.Assertions.assertEquals(60, demandeCrea.get("delaiMinutes").asInt());
        org.junit.jupiter.api.Assertions.assertEquals("Bilan rénal", demandeCrea.get("bilan").asText());
        org.junit.jupiter.api.Assertions.assertEquals("Oligurie depuis 48 h", demandeCrea.get("renseignements").asText());
        org.junit.jupiter.api.Assertions.assertTrue(trouver(creees, "typeId", String.valueOf(gly)).get("bilan").isNull());
        prescription = json.readTree(envoyer(admin, "/api/laboratoire/demandes/lot", Map.of("consultationId", consultation,
                "typeIds", java.util.List.of(gly)), 201));
        org.junit.jupiter.api.Assertions.assertEquals(0, prescription.get("creees").size());
        org.junit.jupiter.api.Assertions.assertEquals("Glycémie à jeun", prescription.get("ignorees").get(0).asText());

        // Prélèvement groupé : créatinine et urée partagent le tube « Sérum ou plasma ».
        var ids = new java.util.ArrayList<Integer>();
        for (var demande : creees) ids.add(demande.get("id").asInt());
        var etiquettes = json.readTree(envoyer(admin, "/api/laboratoire/demandes/prelever-lot", Map.of("ids", ids), 200));
        org.junit.jupiter.api.Assertions.assertEquals(4, etiquettes.size());
        var tube = trouver(etiquettes, "nature", "Sérum ou plasma");
        org.junit.jupiter.api.Assertions.assertEquals(2, tube.get("examens").size());
        org.junit.jupiter.api.Assertions.assertTrue(tube.get("code").asText().matches("L\\d{6}-\\d{5}"));
        org.junit.jupiter.api.Assertions.assertTrue(tube.get("urgent").asBoolean());
        org.junit.jupiter.api.Assertions.assertEquals("M", tube.get("sexe").asText());
        envoyer(admin, "/api/laboratoire/demandes/prelever-lot", Map.of("ids", ids), 409);
        // Parcours de la paillasse : les tubes prélevés attendent la réception, pas encore la saisie.
        mvc.perform(get("/api/laboratoire/demandes").param("file", "reception").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == " + ids.get(0) + ")]").exists());
        mvc.perform(get("/api/laboratoire/demandes").param("file", "saisie").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == " + ids.get(0) + ")]").doesNotExist());
        mvc.perform(get("/api/laboratoire/delais").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.aReceptionner").isNumber());
        // Scan du tube : retrouve ses deux examens sans saisir le nom du patient ; un code inconnu est signalé.
        mvc.perform(get("/api/laboratoire/echantillons/" + tube.get("code").asText().toLowerCase())
                        .header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/laboratoire/echantillons/L000000-00000").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isNotFound());
        var recus = json.readTree(envoyer(admin, "/api/laboratoire/echantillons/reception",
                Map.of("code", tube.get("code").asText(), "accepte", true), 200));
        org.junit.jupiter.api.Assertions.assertEquals(2, recus.size());
        var recu = recus.get(0);
        org.junit.jupiter.api.Assertions.assertEquals(java.time.Instant.parse(recu.get("recuLe").asText()).plusSeconds(60 * 60L),
                java.time.Instant.parse(recu.get("echeance").asText()));
        org.junit.jupiter.api.Assertions.assertFalse(recu.get("enRetard").asBoolean());
        var reetiquetees = json.readTree(mvc.perform(get("/api/laboratoire/etiquettes").param("ids", ids.get(0) + "," + ids.get(1))
                .header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8));
        org.junit.jupiter.api.Assertions.assertTrue(reetiquetees.size() >= 1);

        // Passage en routine : nouveau délai cible et trace dans le journal.
        int idGly = trouver(creees, "typeId", String.valueOf(gly)).get("id").asInt();
        var routine = json.readTree(mvc.perform(put("/api/laboratoire/demandes/" + idGly + "/priorite").header(HttpHeaders.AUTHORIZATION, admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"priorite\":\"ROUTINE\"}")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        org.junit.jupiter.api.Assertions.assertEquals(240, routine.get("delaiMinutes").asInt());
        org.junit.jupiter.api.Assertions.assertTrue(routine.get("journal").toString().contains("PRIORITE"));

        mvc.perform(put("/api/laboratoire/types/" + gly + "/delais").header(HttpHeaders.AUTHORIZATION, admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"routine\":60,\"urgence\":90}")).andExpect(status().isBadRequest());
        mvc.perform(put("/api/laboratoire/types/" + gly + "/delais").header(HttpHeaders.AUTHORIZATION, admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"routine\":180,\"urgence\":20}")).andExpect(status().isOk());

        var delais = json.readTree(mvc.perform(get("/api/laboratoire/delais").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        org.junit.jupiter.api.Assertions.assertTrue(delais.get("enCours").asInt() >= 5);
        org.junit.jupiter.api.Assertions.assertTrue(delais.get("urgentes").asInt() >= 4);
        var urgentes = json.readTree(mvc.perform(get("/api/laboratoire/demandes").param("urgentes", "true")
                .header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8));
        for (var demande : urgentes) org.junit.jupiter.api.Assertions.assertEquals("URGENT", demande.get("priorite").asText());
    }

    @Test
    void laboratoireQualiteWestgardEtAppareils() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        var catalogue = json.readTree(mvc.perform(get("/api/laboratoire/catalogue").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        var aImporter = new java.util.ArrayList<Map<String, Object>>();
        for (String code : java.util.List.of("GLY", "CREA")) {
            if (trouver(catalogue.get("examens"), "code", code).get("typeId").isNull()) aImporter.add(Map.of("code", code, "prix", 2000));
        }
        if (!aImporter.isEmpty()) envoyer(admin, "/api/laboratoire/catalogue/importer", Map.of("examens", aImporter), 201);
        catalogue = json.readTree(mvc.perform(get("/api/laboratoire/catalogue").header(HttpHeaders.AUTHORIZATION, admin))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        int gly = trouver(catalogue.get("examens"), "code", "GLY").get("typeId").asInt();
        int crea = trouver(catalogue.get("examens"), "code", "CREA").get("typeId").asInt();
        var references = json.readTree(mvc.perform(get("/api/laboratoire/types/" + gly + "/references").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        String parametre = references.get(0).get("parametre").asText();

        // Appareil : maintenance planifiée tous les 30 jours depuis une mise en service il y a 40 jours → en retard.
        var appareil = json.readTree(envoyer(admin, "/api/laboratoire/qualite/appareils", Map.of("nom", "Automate biochimie QC",
                "fabricant", "Mindray", "modele", "BS-240", "section", "Biochimie", "frequenceMaintenance", 30,
                "miseEnService", java.time.LocalDate.now().minusDays(40).toString(), "typeIds", java.util.List.of(gly)), 201));
        long appareilId = appareil.get("id").asLong();
        org.junit.jupiter.api.Assertions.assertTrue(appareil.get("maintenanceEnRetard").asBoolean());
        org.junit.jupiter.api.Assertions.assertEquals("SANS_CONTROLE", appareil.get("etatControle").asText());
        envoyer(admin, "/api/laboratoire/qualite/appareils", Map.of("nom", "automate BIOCHIMIE qc"), 409);

        // Matériel de contrôle : paramètre mesuré de l'examen, examen réalisé par l'appareil.
        String qc = "/api/laboratoire/qualite/controles";
        Map<String, Object> lot = new java.util.HashMap<>(Map.of("appareilId", appareilId, "typeId", gly, "parametre", parametre,
                "niveau", "Normal", "lot", "QC-26-A", "cible", 1.00, "ecartType", 0.05,
                "peremption", java.time.LocalDate.now().plusDays(90).toString()));
        var controle = json.readTree(envoyer(admin, qc, lot, 201));
        long controleId = controle.get("id").asLong();
        org.junit.jupiter.api.Assertions.assertEquals("A_FAIRE", controle.get("etat").asText());
        envoyer(admin, qc, lot, 409);
        var faux = new java.util.HashMap<>(lot);
        faux.put("parametre", "Inexistant");
        envoyer(admin, qc, faux, 400);
        faux = new java.util.HashMap<>(lot);
        faux.put("typeId", crea);
        envoyer(admin, qc, faux, 400);
        faux = new java.util.HashMap<>(lot);
        faux.put("ecartType", 0);
        envoyer(admin, qc, faux, 400);

        // Westgard : conforme, alerte 1-2s puis rejet 2-2s.
        String mesures = qc + "/" + controleId + "/mesures";
        org.junit.jupiter.api.Assertions.assertEquals("ACCEPTE", json.readTree(envoyer(admin, mesures, Map.of("valeur", 1.02), 201)).get("statut").asText());
        var disponibles = json.readTree(mvc.perform(get("/api/laboratoire/qualite/disponibles").param("typeId", String.valueOf(gly))
                .header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        org.junit.jupiter.api.Assertions.assertEquals("CONFORME", trouver(disponibles, "id", String.valueOf(appareilId)).get("etatControle").asText());
        var alerte = json.readTree(envoyer(admin, mesures, Map.of("valeur", 1.12), 201));
        org.junit.jupiter.api.Assertions.assertEquals("ALERTE", alerte.get("statut").asText());
        org.junit.jupiter.api.Assertions.assertEquals("1-2s", alerte.get("regles").asText());
        var rejet = json.readTree(envoyer(admin, mesures, Map.of("valeur", 1.13, "commentaire", "Deuxième passage haut"), 201));
        org.junit.jupiter.api.Assertions.assertEquals("REJETE", rejet.get("statut").asText());
        org.junit.jupiter.api.Assertions.assertEquals("2-2s", rejet.get("regles").asText());
        disponibles = json.readTree(mvc.perform(get("/api/laboratoire/qualite/disponibles").param("typeId", String.valueOf(gly))
                .header(HttpHeaders.AUTHORIZATION, admin)).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        org.junit.jupiter.api.Assertions.assertTrue(trouver(disponibles, "id", String.valueOf(appareilId)).get("bloque").asBoolean());

        // Un résultat patient ne peut pas être produit sur l'appareil tant que le contrôle est rejeté.
        Patient patient = new Patient();
        patient.setNom("Coulibaly");
        patient.setPrenom("Awa");
        patient.setSexe("Femme");
        patient.setPhone("70009988");
        patient.setDateNaissance(java.time.LocalDate.now().minusYears(42));
        patient.setRoleType(roles.findByNom("PATIENT").orElseThrow());
        patient.setEmail("patient-qualite@example.test");
        patient.setPassword(motsDePasse.encode("test-patient-qualite"));
        patient = patients.save(patient);
        MotifConsultation motif = new MotifConsultation();
        motif.setNom("Contrôle glycémie");
        motif.setPrix(2000);
        motif = motifs.save(motif);
        String demande = demandeLabo(admin, consultationLabo(admin, patient, motif), gly);
        var contexte = json.readTree(mvc.perform(get(demande + "/contexte").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        var lignes = mesuresLabo(contexte, Map.of(references.get(0).get("code").asText(), "0.95"));
        envoyer(admin, demande + "/saisir", Map.of("mesures", lignes, "appareilId", appareilId), 409);

        // Action corrective documentée, nouveau passage conforme : la saisie redevient possible.
        String action = "/api/laboratoire/qualite/mesures/";
        mvc.perform(put(action + rejet.get("id").asLong() + "/action").header(HttpHeaders.AUTHORIZATION, admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"Recalibration du glucose\"}")).andExpect(status().isOk());
        mvc.perform(put(action + rejet.get("id").asLong() + "/action").header(HttpHeaders.AUTHORIZATION, admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"\"}")).andExpect(status().isBadRequest());
        var conforme = json.readTree(envoyer(admin, mesures, Map.of("valeur", 0.99), 201));
        org.junit.jupiter.api.Assertions.assertEquals("ACCEPTE", conforme.get("statut").asText());
        mvc.perform(put(action + conforme.get("id").asLong() + "/action").header(HttpHeaders.AUTHORIZATION, admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"Rien\"}")).andExpect(status().isConflict());
        var saisie = json.readTree(envoyer(admin, demande + "/saisir", Map.of("mesures", lignes, "appareilId", appareilId), 200));
        org.junit.jupiter.api.Assertions.assertEquals("Automate biochimie QC", saisie.get("appareil").asText());

        // Panne puis réparation : le contrôle doit être repassé avant de valider.
        String interventions = "/api/laboratoire/qualite/appareils/" + appareilId + "/interventions";
        var enPanne = json.readTree(envoyer(admin, interventions, Map.of("nature", "PANNE", "description", "Erreur lampe"), 201));
        org.junit.jupiter.api.Assertions.assertEquals("EN_PANNE", enPanne.get("statut").asText());
        disponibles = json.readTree(mvc.perform(get("/api/laboratoire/qualite/disponibles").param("typeId", String.valueOf(gly))
                .header(HttpHeaders.AUTHORIZATION, admin)).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        org.junit.jupiter.api.Assertions.assertTrue(trouver(disponibles, "id", String.valueOf(appareilId)).get("message").asText().contains("en panne"));
        var repare = json.readTree(envoyer(admin, interventions, Map.of("nature", "REPARATION", "description", "Lampe remplacée",
                "intervenant", "Technicien fournisseur"), 201));
        org.junit.jupiter.api.Assertions.assertEquals("A_REFAIRE", repare.get("etatControle").asText());
        envoyer(biologiste(), demande + "/valider", Map.of("saisiLe", saisie.get("saisiLe").asText()), 409);
        envoyer(admin, mesures, Map.of("valeur", 1.01), 201);
        envoyer(biologiste(), demande + "/valider", Map.of("saisiLe", saisie.get("saisiLe").asText()), 200);

        // Maintenance enregistrée : plus en retard. Historique et série de Levey-Jennings.
        var entretenu = json.readTree(envoyer(admin, interventions, Map.of("nature", "MAINTENANCE", "description", "Maintenance mensuelle"), 201));
        org.junit.jupiter.api.Assertions.assertFalse(entretenu.get("maintenanceEnRetard").asBoolean());
        envoyer(admin, interventions, Map.of("nature", "MAINTENANCE", "description", "Futur",
                "date", java.time.LocalDate.now().plusDays(2).toString()), 400);
        var historique = json.readTree(mvc.perform(get(interventions).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        org.junit.jupiter.api.Assertions.assertEquals(3, historique.size());
        var serie = json.readTree(mvc.perform(get(mesures).param("jours", "30").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        org.junit.jupiter.api.Assertions.assertEquals(5, serie.get("mesures").size());
        org.junit.jupiter.api.Assertions.assertEquals(4, serie.get("statistiques").get("n").asInt());

        // Une série commencée ne change pas de cible ; un appareil hors service ne passe plus de contrôle.
        var modifie = new java.util.HashMap<>(lot);
        modifie.put("cible", 1.10);
        mvc.perform(put(qc + "/" + controleId).header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(modifie))).andExpect(status().isConflict());
        modifie = new java.util.HashMap<>(lot);
        modifie.put("actif", false);
        mvc.perform(put(qc + "/" + controleId).header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(modifie))).andExpect(status().isOk());
        envoyer(admin, mesures, Map.of("valeur", 1.0), 409);
        envoyer(admin, interventions, Map.of("nature", "MISE_HORS_SERVICE", "description", "Remplacé"), 201);
        envoyer(admin, interventions, Map.of("nature", "MAINTENANCE", "description", "Impossible"), 409);
    }

    @Test
    void laboratoireAidesDeSaisieEtCategoriesAutomatiques() throws Exception {
        String admin = login("admin@example.test", "test-admin-password");
        // Dictionnaire : unité et type connus pour les paramètres du catalogue, unités et disciplines usuelles.
        var dictionnaire = json.readTree(mvc.perform(get("/api/laboratoire/dictionnaire").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        var creatinine = trouver(dictionnaire.get("parametres"), "code", "CREA");
        org.junit.jupiter.api.Assertions.assertEquals("µmol/L", creatinine.get("unite").asText());
        // Créatinine : normes selon l’âge et le sexe, donc pas de borne unique mais toutes les normes et un résumé.
        org.junit.jupiter.api.Assertions.assertTrue(creatinine.get("typeReference").isNull());
        org.junit.jupiter.api.Assertions.assertEquals(5, creatinine.get("references").size());
        org.junit.jupiter.api.Assertions.assertTrue(creatinine.get("norme").asText().contains("Homme"));
        var glycemie = trouver(dictionnaire.get("parametres"), "code", "GLY");
        org.junit.jupiter.api.Assertions.assertEquals("QUANTITATIVE", glycemie.get("typeReference").asText());
        org.junit.jupiter.api.Assertions.assertEquals("g/L", glycemie.get("unite").asText());
        org.junit.jupiter.api.Assertions.assertTrue(dictionnaire.get("unites").toString().contains("mmol/L"));
        org.junit.jupiter.api.Assertions.assertTrue(dictionnaire.get("disciplines").toString().contains("Hématologie"));

        // Catégories usuelles créées une seule fois, même en rappelant.
        var categories = json.readTree(envoyer(admin, "/api/laboratoire/categories/usuelles", Map.of(), 200));
        int total = categories.size();
        trouver(categories, "nom", "Parasitologie");
        org.junit.jupiter.api.Assertions.assertEquals(total, json.readTree(envoyer(admin, "/api/laboratoire/categories/usuelles", Map.of(), 200)).size());

        // Un type créé avec une discipline nouvelle crée sa catégorie ; une modification sans discipline la conserve.
        var type = json.readTree(envoyer(admin, "/api/laborantin/type-analyses/ajouter",
                Map.of("nom", "Coproculture", "prix", 6000, "discipline", "Bactériologie", "echantillon", "Selles"), 200));
        mvc.perform(put("/api/laborantin/type-analyses/modifier/" + type.get("id").asInt()).header(HttpHeaders.AUTHORIZATION, admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"nom\":\"Coproculture\",\"prix\":6500}")).andExpect(status().isOk());
        org.junit.jupiter.api.Assertions.assertEquals("Bactériologie", typesAnalyses.findById(type.get("id").asInt()).orElseThrow().getDiscipline());
        categories = json.readTree(envoyer(admin, "/api/laboratoire/categories/usuelles", Map.of(), 200));
        org.junit.jupiter.api.Assertions.assertEquals(total + 1, categories.size());

        // Une demande reçoit automatiquement la catégorie de sa discipline.
        Patient patient = new Patient();
        patient.setNom("Diallo");
        patient.setPrenom("Kadia");
        patient.setSexe("Femme");
        patient.setPhone("70009944");
        patient.setDateNaissance(java.time.LocalDate.now().minusYears(28));
        patient.setRoleType(roles.findByNom("PATIENT").orElseThrow());
        patient.setEmail("patient-aide@example.test");
        patient.setPassword(motsDePasse.encode("test-patient-aide"));
        patient = patients.save(patient);
        MotifConsultation motif = new MotifConsultation();
        motif.setNom("Diarrhée");
        motif.setPrix(2000);
        motif = motifs.save(motif);
        int consultation = consultationLabo(admin, patient, motif);
        var demande = json.readTree(envoyer(admin, "/api/laboratoire/demandes", Map.of("consultationId", consultation, "typeId", type.get("id").asInt()), 201));
        org.junit.jupiter.api.Assertions.assertEquals("Bactériologie", demande.get("categorie").asText());

        // Ancien formulaire d’analyse : sans catégorie choisie, celle de la discipline est appliquée.
        var analyse = json.readTree(envoyer(admin, "/api/medecin/analyses/ajouter", Map.of("appareilUtilise", "Microscope",
                "patient", Map.of("id", patient.getId()), "typeAnalyse", Map.of("id", type.get("id").asInt())), 200));
        org.junit.jupiter.api.Assertions.assertEquals("Bactériologie", analyse.get("categorieAnalyse").get("nom").asText());
    }

    private int consultationLabo(String admin, Patient patient, MotifConsultation motif) throws Exception {
        var ticket = json.readTree(envoyer(admin, "/api/receptionniste/ticket/Creer", Map.of("description", "Laboratoire",
                "tel", patient.getPhone(), "motifConsultation", Map.of("id", motif.getId()), "patientId", patient.getId()), 201));
        return json.readTree(envoyer(admin, "/api/medecin/Consultation/ajouter", Map.of("ticketId", ticket.get("id").asLong(),
                "description", "Bilan", "note", "Contrôle"), 201)).get("id").asInt();
    }

    private String demandeLabo(String admin, int consultation, int type) throws Exception {
        var demande = json.readTree(envoyer(admin, "/api/laboratoire/demandes", Map.of("consultationId", consultation, "typeId", type), 201));
        String chemin = "/api/laboratoire/demandes/" + demande.get("id").asInt();
        reglerAnalyse(admin, demande.get("ticketId").asLong(), demande.get("id").asInt());
        envoyer(admin, chemin + "/prelever", Map.of("code", "E-" + demande.get("id").asInt(), "nature", "Sang"), 200);
        envoyer(admin, chemin + "/reception", Map.of("accepte", true), 200);
        return chemin;
    }

    /** Règle l'analyse à la caisse (la facture de la visite est ouverte si besoin) : le laboratoire ne prélève qu'après. */
    private void reglerAnalyse(String admin, long ticketId, int analyseId) throws Exception {
        String facture = "/api/caisse/tickets/" + ticketId + "/facture";
        envoyer(admin, facture, Map.of(), 200);
        long reste = json.readTree(envoyer(admin, facture + "/analyses/" + analyseId, Map.of(), 200)).get("reste").asLong();
        if (reste > 0) {
            envoyer(admin, facture + "/paiements", Map.of("montant", reste, "mode", "ESPECES",
                    "reference", java.util.UUID.randomUUID().toString()), 200);
        }
    }

    private void envoyerPut(String jeton, String chemin, Map<String, ?> corps) throws Exception {
        mvc.perform(put(chemin).header(HttpHeaders.AUTHORIZATION, jeton)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(corps))).andExpect(status().isOk());
    }

    private java.util.List<Map<String, Object>> mesuresLabo(tools.jackson.databind.JsonNode contexte, Map<String, String> valeurs) {
        var lignes = new java.util.ArrayList<Map<String, Object>>();
        for (var norme : contexte.get("normes")) {
            String valeur = valeurs.get(norme.get("code").asText());
            if (valeur != null) lignes.add(Map.of("reference", norme, "valeur", valeur));
        }
        return lignes;
    }

    private tools.jackson.databind.JsonNode mesureLabo(tools.jackson.databind.JsonNode mesures, String code) {
        for (var mesure : mesures) if (code.equals(mesure.get("reference").get("code").asText())) return mesure;
        throw new AssertionError("Paramètre absent : " + code);
    }

    private tools.jackson.databind.JsonNode trouver(tools.jackson.databind.JsonNode liste, String champ, String valeur) {
        for (var element : liste) {
            var noeud = element.get(champ);
            // Jackson 3 lit un null JSON comme "" : on garde "null" pour le comparer.
            if (valeur.equals(noeud == null || noeud.isNull() ? "null" : noeud.asString())) return element;
        }
        throw new AssertionError("Introuvable : " + champ + " = " + valeur);
    }

    private String appeler(HttpMethod methode, String jeton, String chemin, Map<String, ?> corps, int attendu) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request(methode, chemin).header(HttpHeaders.AUTHORIZATION, jeton)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(corps)))
                .andExpect(status().is(attendu)).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String envoyer(String jeton, String chemin, Map<String, ?> corps, int attendu) throws Exception {
        return mvc.perform(post(chemin).header(HttpHeaders.AUTHORIZATION, jeton)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(corps)))
                .andExpect(status().is(attendu)).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    /** Le mot de passe donné par la direction ne sert qu'à choisir le sien : rien d'autre ne s'ouvre avant. */
    private String premiereConnexion(String email, String depart) throws Exception {
        String jeton = login(email, depart);
        mvc.perform(get("/api/personnel/medecins").header(HttpHeaders.AUTHORIZATION, jeton)).andExpect(status().isForbidden());
        return "Bearer " + json.readTree(mvc.perform(put("/api/auth/mot-de-passe").header(HttpHeaders.AUTHORIZATION, jeton).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("ancienMotDePasse", depart, "nouveauMotDePasse", depart + "-choisi"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("token").asText();
    }

    private String login(String email, String password) throws Exception {
        String response = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.token").isString())
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(response).get("token").asText();
    }

    private MockMultipartFile csv(String lignes) {
        String contenu = "\uFEFF" + ImportReferencesLaboratoire.ENTETE + "\r\n" + lignes;
        return new MockMultipartFile("fichier", "references.csv", "text/csv", contenu.getBytes(StandardCharsets.UTF_8));
    }

    private MockMultipartHttpServletRequestBuilder account(HttpMethod method, String path, String admin,
                                                           Long departementId, Long roleId) {
        MockMultipartHttpServletRequestBuilder request = multipart(method, path);
        request.header(HttpHeaders.AUTHORIZATION, admin)
                .param("nom", "Démo").param("prenom", "Accueil").param("username", "accueil")
                .param("email", "accueil@example.test").param("phone", "70000000")
                .param("sexe", "F").param("adresse", "Bamako").param("specialite", "")
                .param("roletypeId", roleId.toString()).param("departementId", departementId.toString());
        return request;
    }
}
