package Gestion.Clinique.Samake;

import Gestion.Clinique.Samake.Assurance.Bordereau;
import Gestion.Clinique.Samake.Assurance.BordereauRepository;
import Gestion.Clinique.Samake.Assurance.Organisme;
import Gestion.Clinique.Samake.Assurance.OrganismeRepository;
import Gestion.Clinique.Samake.Model.Consultation;
import Gestion.Clinique.Samake.Model.MotifConsultation;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.Ticket;
import Gestion.Clinique.Samake.Model.TypeAnalyse;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.ConsultationRepository;
import Gestion.Clinique.Samake.Repository.MotifConsultationRepository;
import Gestion.Clinique.Samake.Repository.PatientRepository;
import Gestion.Clinique.Samake.Repository.TicketRepository;
import Gestion.Clinique.Samake.Repository.TypeAnalyseRepository;
import Gestion.Clinique.Samake.Repository.RoleRepository;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Ce que le test complet avant la mise en ligne a trouvé : fiches sans nom, erreurs muettes, inscription sans limite, cartes manquantes. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:keneyaso-deploiement;MODE=MySQL", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop", "keneyaso.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "keneyaso.admin.email=admin-deploiement@example.test", "keneyaso.admin.password=test-admin-password", "keneyaso.mail.enabled=false"})
@AutoConfigureMockMvc
@org.springframework.test.context.TestExecutionListeners(org.springframework.test.context.support.DependencyInjectionTestExecutionListener.class)
class AvantDeploiementTest {
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private RoleRepository roles;
    @Autowired private UtilisateurRepository utilisateurs;
    @Autowired private PasswordEncoder motsDePasse;
    @Autowired private PatientRepository patients;
    @Autowired private OrganismeRepository organismes;
    @Autowired private BordereauRepository bordereaux;
    @Autowired private TypeAnalyseRepository types;
    @Autowired private TicketRepository tickets;
    @Autowired private MotifConsultationRepository motifs;
    @Autowired private ConsultationRepository consultations;

    @Test
    void uneFicheSansNomEstRefusee() throws Exception {
        String admin = admin();
        for (String chemin : new String[]{"/api/admin/departement/creer", "/api/laborantin/CategorieAnalyse/ajouter", "/api/laborantin/type-analyses/ajouter"}) {
            appel(admin, post(chemin), Map.of()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value(containsString("Indiquez le nom")));
            appel(admin, post(chemin), Map.of("nom", "   ")).andExpect(status().isBadRequest());
        }
        int id = json.readTree(appel(admin, post("/api/laborantin/CategorieAnalyse/ajouter"), Map.of("nom", "  Bilan   du foie ")).andExpect(status().isOk())
                .andExpect(jsonPath("$.nom").value("Bilan du foie")).andReturn().getResponse().getContentAsString()).get("id").asInt();
        appel(admin, put("/api/laborantin/CategorieAnalyse/modifier/" + id), Map.of("nom", "")).andExpect(status().isBadRequest());
        // Un médecin prescrit des analyses mais ne règle pas les listes du laboratoire.
        appel(compte("MEDECIN", "medecin-deploiement"), put("/api/laborantin/CategorieAnalyse/modifier/" + id), Map.of("nom", "Autre")).andExpect(status().isForbidden());
        appel(admin, post("/api/laborantin/type-analyses/ajouter"), Map.of("nom", "Bilirubine", "prix", -5)).andExpect(status().isBadRequest());
    }

    @Test
    void unElementInconnuDonneUnMessageClair() throws Exception {
        String admin = admin();
        for (String action : new String[]{"prise-en-charge", "liberer", "traiter"})
            appel(admin, put("/api/medecin/ticket/" + action + "/999999"), null).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.detail").value("Ticket introuvable."));
        appel(admin, delete("/api/medecin/patients/supprimer/999999"), null).andExpect(status().isNotFound());
        appel(admin, post("/api/medecin/analyses/ajouter"), Map.of()).andExpect(status().isBadRequest());
        appel(admin, post("/api/laborantin/resultats-examens/ajouter"), Map.of()).andExpect(status().isBadRequest());
        appel(admin, post("/api/medecin/prescriptions/controle"), Map.of()).andExpect(status().isBadRequest());
        appel(admin, post("/api/medecin/prescriptions/mon-cachet"), null).andExpect(status().is4xxClientError());
        appel(admin, get("/api/admin/utilisateurs/patients/count"), null).andExpect(status().isOk()).andExpect(content().string("0"));
    }

    @Test
    void unEnvoiVideNEffacePasLesReglages() throws Exception {
        String admin = admin();
        appel(admin, put("/api/depenses/parametres"), Map.of("seuilValidation", 25000)).andExpect(status().isOk());
        appel(admin, put("/api/depenses/parametres"), Map.of()).andExpect(status().isBadRequest());
        appel(admin, get("/api/depenses/parametres"), null).andExpect(jsonPath("$.seuilValidation").value(25000));
        appel(admin, put("/api/rapports/parametres"), Map.of()).andExpect(status().isBadRequest());
    }

    @Test
    void lePharmacienEtLInfirmierVoientLeurTravail() throws Exception {
        appel(compte("PHARMACIEN", "pharmacien-deploiement"), get("/api/tableau-de-bord/a-traiter"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].cle", hasItems("ordonnances", "stock-bas", "peremptions")));
        appel(compte("INFIRMIER", "infirmier-deploiement"), get("/api/tableau-de-bord/a-traiter"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].cle", hasItems("soins-retard", "consignes"))).andExpect(jsonPath("$[*].cle", not(hasItem("ordonnances"))));
    }

    @Test
    void lInscriptionPubliqueEstLimiteeParPoste() throws Exception {
        for (int i = 0; i < 8; i++) inscrire("robot").andExpect(status().isBadRequest());
        inscrire("robot").andExpect(status().isTooManyRequests());
    }

    @Test
    void unBordereauAbandonneNeBloquePasLesSuivants() {
        Organisme amo = organismes.save(new Organisme("AMO numérotation", Organisme.Type.AMO));
        LocalDate jour = LocalDate.of(2031, 1, 31);
        Bordereau premier = bordereaux.save(new Bordereau("BRD-2031-0001", amo, jour, jour, null));
        bordereaux.save(new Bordereau("BRD-2031-0002", amo, jour, jour, null));
        bordereaux.delete(premier);
        org.junit.jupiter.api.Assertions.assertEquals("BRD-2031-0002", bordereaux.dernierNumero("BRD-2031-"));
        org.junit.jupiter.api.Assertions.assertNull(bordereaux.dernierNumero("BRD-2032-"));
    }

    /** L'infirmier n'ouvre pas toujours le dossier médical : l'allergie doit se voir là où il donne le médicament. */
    @Test
    void laFicheDeSoinsMontreLesAllergies() throws Exception {
        String admin = admin();
        Patient patient = new Patient();
        patient.setNom("Allergique");
        patient = patients.save(patient);
        String medecin = compte("MEDECIN", "medecin-allergies");
        String jeton = json.readTree(appel(medecin, post("/api/dossiers/" + patient.getId() + "/ouvrir"), Map.of("motDePasse", "mdp-medecin-allergies"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("jeton").asText();
        appel(medecin, post("/api/dossiers/" + patient.getId() + "/allergies").header("X-Ouverture-Dossier", jeton),
                Map.of("agent", "Pénicilline", "categorie", "MEDICAMENT", "severite", "SEVERE", "reaction", "Œdème")).andExpect(status().isCreated());
        appel(admin, post("/api/hospitalisation/unites"), Map.of("nom", "Médecine (allergies)")).andExpect(status().isCreated());
        var unites = json.readTree(appel(admin, get("/api/hospitalisation/plan"), null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("unites");
        String plan = appel(admin, post("/api/hospitalisation/chambres"), Map.of("uniteId", unites.get(0).get("id").asLong(), "numero", "A1",
                "categorie", "COMMUNE", "tarifNuitee", 5000, "nombreLits", 1)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long lit = json.readTree(plan).get("unites").get(0).get("chambres").get(0).get("lits").get(0).get("id").asLong();
        long sejour = json.readTree(appel(admin, post("/api/hospitalisation/sejours"), Map.of("patientId", patient.getId(), "litId", lit, "motif", "Fièvre"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
        appel(admin, get("/api/soins/sejours/" + sejour), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.allergies[0]").value("Pénicilline (Œdème)")).andExpect(jsonPath("$.allergiesMedicamenteuses[0]").value("Pénicilline"));
    }

    @Test
    void unMedicamentSansPrixSeVoitAvantDeLeRemettre() throws Exception {
        String admin = admin();
        appel(admin, post("/api/pharmacie/lots"), Map.of("produit", "Zinc sans prix", "presentation", "comprimé", "numeroLot", "Z1",
                "peremption", LocalDate.now().plusYears(1).toString(), "quantite", 10)).andExpect(status().is2xxSuccessful());
        appel(admin, get("/api/pharmacie/lots").param("recherche", "Zinc sans prix").param("disponible", "true"), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].prixVente").value(0));
    }

    /** La sage-femme demande le bilan prénatal, mais seulement pour une grossesse suivie, sans saisir ni valider de résultat. */
    @Test
    void laSageFemmeDemandeLeBilanPrenatal() throws Exception {
        String sageFemme = compte("SAGE_FEMME", "sage-femme-bilan");
        TypeAnalyse examen = new TypeAnalyse();
        examen.setNom("Glycémie bilan prénatal");
        examen.setPrix(1500);
        int type = types.save(examen).getId();
        Patient enceinte = visite("Enceinte").getPatient();
        long grossesse = json.readTree(appel(sageFemme, post("/api/maternite/grossesses"), Map.of("patientId", enceinte.getId(),
                "ddr", LocalDate.now().minusWeeks(20).toString(), "gestite", 1, "parite", 0)).andExpect(status().is2xxSuccessful())
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
        int consultation = json.readTree(appel(sageFemme, post("/api/maternite/grossesses/" + grossesse + "/laboratoire"), null)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("consultationId").asInt();
        String demandes = appel(sageFemme, post("/api/laboratoire/demandes/lot"), Map.of("consultationId", consultation, "typeIds", java.util.List.of(type)))
                .andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString();
        int demande = json.readTree(demandes).get("creees").get(0).get("id").asInt();
        appel(sageFemme, get("/api/laboratoire/demandes"), null).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        appel(sageFemme, post("/api/laboratoire/demandes/" + demande + "/saisir"), Map.of("texte", "0,9")).andExpect(status().isForbidden());
        appel(sageFemme, post("/api/laboratoire/demandes/" + demande + "/valider"), Map.of()).andExpect(status().isForbidden());

        appel(sageFemme, get("/api/maternite/grossesses/" + grossesse + "/laboratoire"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(demande)).andExpect(jsonPath("$[0].regle").value(false));
        // Une autre sage-femme ne voit ni la demande, ni sa trace dans les délais du laboratoire.
        String collegue = compte("SAGE_FEMME", "sage-femme-collegue");
        appel(collegue, get("/api/maternite/grossesses/" + grossesse + "/laboratoire"), null).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        appel(collegue, get("/api/laboratoire/delais"), null).andExpect(status().isOk()).andExpect(jsonPath("$.enCours").value(0));
        appel(sageFemme, get("/api/laboratoire/delais"), null).andExpect(status().isOk()).andExpect(jsonPath("$.enCours").value(1));
        appel(sageFemme, get("/api/laboratoire/suivis-critiques/total"), null).andExpect(status().isOk()).andExpect(jsonPath("$").value(0));

        // Une patiente sans grossesse suivie : la consultation du médecin ne lui ouvre pas les analyses.
        Ticket autreVisite = visite("Sans grossesse");
        Consultation autre = new Consultation();
        autre.setPatient(autreVisite.getPatient());
        autre.setTicket(autreVisite);
        autre.setDateCreation(new java.util.Date());
        compte("MEDECIN", "medecin-bilan");
        autre.setMedecin(utilisateurs.findByEmail("medecin-bilan@example.test").orElseThrow());
        int etrangere = consultations.save(autre).getId();
        appel(sageFemme, post("/api/laboratoire/demandes/lot"), Map.of("consultationId", etrangere, "typeIds", java.util.List.of(type)))
                .andExpect(status().isForbidden());
    }

    /** La direction connaît le mot de passe qu'elle donne à quelqu'un : la personne doit en choisir un autre. Pour elle-même, non. */
    @Test
    void leMotDePasseDonneParLaDirectionEstProvisoire() throws Exception {
        String admin = admin();
        long service = json.readTree(appel(admin, post("/api/admin/departement/creer"), Map.of("nom", "Accueil (mot de passe)")).andExpect(status().is2xxSuccessful())
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
        long id = json.readTree(mvc.perform(compteSaisi(HttpMethod.POST, "ajouter", "nouveau-caissier", "CAISSIER", service, "mot-de-depart-1", admin))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
        String premiere = seConnecter("nouveau-caissier", "mot-de-depart-1", true);
        appel(premiere, put("/api/auth/mot-de-passe"), Map.of("ancienMotDePasse", "mot-de-depart-1", "nouveauMotDePasse", "choisi-par-lui-seul")).andExpect(status().isOk());
        seConnecter("nouveau-caissier", "choisi-par-lui-seul", false);

        mvc.perform(compteSaisi(HttpMethod.PUT, "modifier/" + id, "nouveau-caissier", "CAISSIER", service, "", admin)).andExpect(status().isOk());
        seConnecter("nouveau-caissier", "choisi-par-lui-seul", false);
        mvc.perform(compteSaisi(HttpMethod.PUT, "modifier/" + id, "nouveau-caissier", "CAISSIER", service, "mot-de-depart-2", admin)).andExpect(status().isOk());
        seConnecter("nouveau-caissier", "mot-de-depart-2", true);

        long moi = utilisateurs.findByEmail("admin-deploiement@example.test").orElseThrow().getId();
        mvc.perform(compteSaisi(HttpMethod.PUT, "modifier/" + moi, "admin-deploiement", "ADMIN", service, "test-admin-password", admin)).andExpect(status().isOk());
        seConnecter("admin-deploiement", "test-admin-password", false);
    }

    private org.springframework.test.web.servlet.RequestBuilder compteSaisi(HttpMethod methode, String action, String nom, String role, long service, String motDePasse, String admin) {
        return multipart(methode, "/api/admin/utilisateurs/" + action).param("nom", nom).param("prenom", "Compte").param("username", nom)
                .param("email", nom + "@example.test").param("motDePasse", motDePasse).param("phone", "76000000").param("sexe", "F").param("adresse", "Bamako")
                .param("specialite", "").param("roletypeId", String.valueOf(roles.findByNom(role).orElseThrow().getId()))
                .param("departementId", String.valueOf(service)).header(HttpHeaders.AUTHORIZATION, admin);
    }

    private String seConnecter(String nom, String motDePasse, boolean provisoire) throws Exception {
        return "Bearer " + json.readTree(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", nom + "@example.test", "password", motDePasse)))).andExpect(status().isOk())
                .andExpect(jsonPath("$.changementMotDePasse").value(provisoire)).andReturn().getResponse().getContentAsString()).get("token").asText();
    }

    private Ticket visite(String nom) {
        Patient patient = new Patient();
        patient.setNom(nom);
        patient.setPrenom("Awa");
        patient.setSexe("F");
        MotifConsultation motif = new MotifConsultation();
        motif.setNom("Visite " + nom);
        Ticket ticket = new Ticket();
        ticket.setPatient(patients.save(patient));
        ticket.setMotifConsultation(motifs.save(motif));
        ticket.setEtat("En Attente");
        ticket.setDateCreation(new java.util.Date());
        return tickets.save(ticket);
    }

    private ResultActions inscrire(String nom) throws Exception {
        return mvc.perform(post("/api/auth/inscription-structure").with(r -> { r.setRemoteAddr("203.0.113.9"); return r; })
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("nom", nom, "email", "x", "password", "court"))));
    }

    private String admin() throws Exception { return connexion("admin-deploiement@example.test", "test-admin-password"); }

    private ResultActions appel(String jeton, MockHttpServletRequestBuilder requete, Object corps) throws Exception {
        requete.header(HttpHeaders.AUTHORIZATION, jeton);
        if (corps != null) requete.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(corps));
        return mvc.perform(requete);
    }

    private String compte(String role, String identifiant) throws Exception {
        Utilisateur u = new Utilisateur();
        u.setNom("Essai");
        u.setPrenom("Compte");
        u.setEmail(identifiant + "@example.test");
        u.setPassword(motsDePasse.encode("mdp-" + identifiant));
        u.setRoleType(roles.findByNom(role).orElseThrow());
        utilisateurs.save(u);
        return connexion(identifiant + "@example.test", "mdp-" + identifiant);
    }

    private String connexion(String email, String motDePasse) throws Exception {
        return "Bearer " + json.readTree(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", motDePasse)))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("token").asText();
    }
}
