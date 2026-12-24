package Gestion.Clinique.Samake;

import Gestion.Clinique.Samake.Repository.RoleRepository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
    void fileDesTicketsFiltreeEtPatientSuivant() throws Exception {
        String plateforme = plateforme();
        String admin = creerEtablissement(plateforme, "Clinique File", "direction@file.test");
        long service = json.readTree(envoyer(admin, post("/api/admin/departement/creer"), "{\"nom\":\"Consultation\"}")).get("id").asLong();
        String medecin = personnel(admin, service, "MEDECIN", "medecin-file", null);
        long motif = json.readTree(envoyer(admin, post("/api/medecin/motifconsultation/Creer"), "{\"nom\":\"Paludisme\",\"prix\":3000}")).get("id").asLong();
        long[] numeros = new long[3];
        long[] tickets = new long[3];
        String[] noms = {"Diarra", "Coulibaly", "Traore"};
        for (int i = 0; i < 3; i++) {
            long patient = json.readTree(mvc.perform(multipart("/api/medecin/patients/ajouter")
                    .param("nom", noms[i]).param("prenom", "Awa").param("phone", "7000000" + i).param("email", "")
                    .param("sexe", "Femme").param("adresse", "Bamako").param("age", "30").header("Authorization", admin))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)).get("id").asLong();
            JsonNode cree = json.readTree(envoyer(admin, post("/api/receptionniste/ticket/Creer"),
                "{\"description\":\"\",\"tel\":\"7000000" + i + "\",\"patientId\":" + patient + ",\"motifConsultation\":{\"id\":" + motif + "}}"));
            tickets[i] = cree.get("id").asLong();
            numeros[i] = cree.get("numero").asLong();
        }
        // Le plus récent d'abord ; recherche par nº de ticket (« nº 12 ») et par motif.
        JsonNode page = json.readTree(mvc.perform(get("/api/receptionniste/ticket/page").param("periode", "jour").header("Authorization", admin))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(tickets[2], page.get("contenu").get(0).get("id").asLong(), page.toString());
        page = json.readTree(mvc.perform(get("/api/receptionniste/ticket/page").param("q", "nº " + numeros[1]).header("Authorization", admin))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(tickets[1], page.get("contenu").get(0).get("id").asLong(), page.toString());
        assertEquals(1, page.get("total").asLong(), page.toString());
        page = json.readTree(mvc.perform(get("/api/receptionniste/ticket/page").param("q", String.valueOf(numeros[1])).header("Authorization", admin))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(tickets[1], page.get("contenu").get(0).get("id").asLong(), page.toString());
        page = json.readTree(mvc.perform(get("/api/receptionniste/ticket/page").param("q", "palud").header("Authorization", admin))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(3, page.get("total").asLong(), page.toString());

        // « Patient suivant » : le premier arrivé, puis le deuxième.
        JsonNode pris = json.readTree(mvc.perform(put("/api/medecin/ticket/suivant").header("Authorization", medecin))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(tickets[0], pris.get("id").asLong(), pris.toString());
        pris = json.readTree(mvc.perform(put("/api/medecin/ticket/suivant").header("Authorization", medecin))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(tickets[1], pris.get("id").asLong(), pris.toString());

        JsonNode compteurs = json.readTree(mvc.perform(get("/api/receptionniste/ticket/compteurs").param("periode", "jour").header("Authorization", medecin))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(3, compteurs.get("TOUS").asLong(), compteurs.toString());
        assertEquals(1, compteurs.get("ATTENTE").asLong(), compteurs.toString());
        assertEquals(2, compteurs.get("PRIS").asLong(), compteurs.toString());
        assertEquals(2, compteurs.get("MES").asLong(), compteurs.toString());
        page = json.readTree(mvc.perform(get("/api/receptionniste/ticket/page").param("etat", "ATTENTE").header("Authorization", medecin))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(1, page.get("total").asLong(), page.toString());
        assertEquals(tickets[2], page.get("contenu").get(0).get("id").asLong(), page.toString());

        mvc.perform(put("/api/medecin/ticket/suivant").header("Authorization", medecin)).andExpect(status().isOk());
        mvc.perform(put("/api/medecin/ticket/suivant").header("Authorization", medecin)).andExpect(status().isNotFound());
    }

    @Test
    void modesDePaiementDeLaStructureEtMotDePasseChangeParLaPersonne() throws Exception {
        String plateforme = plateforme();
        String admin = creerEtablissement(plateforme, "Clinique Modes", "direction@modes.test");
        long service = json.readTree(envoyer(admin, post("/api/admin/departement/creer"), "{\"nom\":\"Caisse\"}")).get("id").asLong();
        String caissier = personnel(admin, service, "CAISSIER", "caisse-modes", null);

        // Sans configuration : les quatre familles par défaut.
        JsonNode defauts = json.readTree(mvc.perform(get("/api/caisse/modes").header("Authorization", caissier))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(4, defauts.size(), defauts.toString());
        // La direction définit ses moyens ; la caisse ne peut pas les modifier.
        mvc.perform(post("/api/admin/modes-paiement").header("Authorization", caissier).contentType(MediaType.APPLICATION_JSON)
            .content("{\"famille\":\"ESPECES\",\"libelle\":\"Espèces\"}")).andExpect(status().isForbidden());
        long especes = json.readTree(envoyer(admin, post("/api/admin/modes-paiement"), "{\"famille\":\"ESPECES\",\"libelle\":\"Espèces\"}")).get("id").asLong();
        JsonNode om = json.readTree(envoyer(admin, post("/api/admin/modes-paiement"),
            "{\"famille\":\"MOBILE_MONEY\",\"libelle\":\"Orange Money\",\"numero\":\"#144*391*123456#\",\"titulaire\":\"Clinique Modes\"}"));
        assertTrue(om.get("referenceObligatoire").asBoolean(), om.toString());
        mvc.perform(post("/api/admin/modes-paiement").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
            .content("{\"famille\":\"CARTE\",\"libelle\":\"orange money\"}")).andExpect(status().isBadRequest());
        JsonNode modes = json.readTree(mvc.perform(get("/api/caisse/modes").header("Authorization", caissier))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(2, modes.size(), modes.toString());
        assertEquals("Orange Money", modes.get(1).get("libelle").asText());

        // Encaissement par Orange Money : référence exigée, nom du moyen sur le reçu et dans le journal.
        long motif = json.readTree(envoyer(admin, post("/api/medecin/motifconsultation/Creer"), "{\"nom\":\"Consultation\",\"prix\":5000}")).get("id").asLong();
        long patient = json.readTree(mvc.perform(multipart("/api/medecin/patients/ajouter")
                .param("nom", "Diallo").param("prenom", "Ami").param("phone", "70 11 22 33").param("email", "")
                .param("sexe", "Femme").param("adresse", "Bamako").param("age", "28").header("Authorization", caissier))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)).get("id").asLong();
        envoyer(caissier, post("/api/receptionniste/ticket/Creer"),
            "{\"description\":\"\",\"tel\":\"70112233\",\"patientId\":" + patient + ",\"motifConsultation\":{\"id\":" + motif + "}}");
        JsonNode du = json.readTree(mvc.perform(get("/api/caisse/patients/" + patient).header("Authorization", caissier))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)).get("dettes").get(0);
        String lignes = "[{\"source\":\"" + du.get("source").asText() + "\",\"id\":" + du.get("id").asLong() + ",\"montant\":" + du.get("reste").asLong() + "}]";
        mvc.perform(post("/api/caisse/patients/" + patient + "/encaissements").header("Authorization", caissier).contentType(MediaType.APPLICATION_JSON)
            .content("{\"mode\":\"MOBILE_MONEY\",\"modePaiementId\":" + om.get("id").asLong() + ",\"reference\":\"" + java.util.UUID.randomUUID() + "\",\"lignes\":" + lignes + "}"))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/api/caisse/patients/" + patient + "/encaissements").header("Authorization", caissier).contentType(MediaType.APPLICATION_JSON)
            .content("{\"mode\":\"CARTE\",\"modePaiementId\":" + om.get("id").asLong() + ",\"referenceExterne\":\"X\",\"reference\":\"" + java.util.UUID.randomUUID() + "\",\"lignes\":" + lignes + "}"))
            .andExpect(status().isBadRequest());
        JsonNode recu = json.readTree(envoyer(caissier, post("/api/caisse/patients/" + patient + "/encaissements"),
            "{\"mode\":\"MOBILE_MONEY\",\"modePaiementId\":" + om.get("id").asLong() + ",\"referenceExterne\":\"PP2512.1234\",\"reference\":\"" + java.util.UUID.randomUUID() + "\",\"lignes\":" + lignes + "}"));
        assertEquals("Orange Money", recu.get("modeLibelle").asText(), recu.toString());
        // Le caissier voit le détail avant de payer, et le reçu le reprend (désignation, quantité, prix unitaire).
        assertEquals("Consultation", du.get("elements").get(0).get("libelle").asText(), du.toString());
        assertEquals(1, du.get("elements").get(0).get("quantite").asInt());
        JsonNode detail = recu.get("lignes").get(0).get("details").get(0);
        assertEquals("Consultation", detail.get("libelle").asText(), recu.toString());
        assertEquals(5000, detail.get("prixUnitaire").asLong());
        assertEquals(5000, recu.get("lignes").get(0).get("totalPrestation").asLong());
        JsonNode relu = json.readTree(mvc.perform(get("/api/caisse/recus/" + recu.get("id").asLong()).header("Authorization", caissier))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(5000, relu.get("lignes").get(0).get("details").get(0).get("montant").asLong(), relu.toString());
        JsonNode jour = json.readTree(mvc.perform(get("/api/caisse/recus").header("Authorization", caissier))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(5000, jour.get("totaux").get("parMoyen").get("Orange Money").asLong(), jour.toString());

        // Désactiver un moyen le retire de la caisse ; le dernier moyen actif ne peut pas l'être.
        String desactive = mvc.perform(put("/api/admin/modes-paiement/" + om.get("id").asLong()).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
            .content("{\"famille\":\"MOBILE_MONEY\",\"libelle\":\"Orange Money\",\"actif\":false}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(desactive.contains("\"actif\":false"), desactive);
        mvc.perform(put("/api/admin/modes-paiement/" + especes).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
            .content("{\"famille\":\"ESPECES\",\"libelle\":\"Espèces\",\"actif\":false}")).andExpect(status().isBadRequest());
        assertEquals(1, json.readTree(mvc.perform(get("/api/caisse/modes").header("Authorization", caissier))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)).size());

        // Mon compte, puis changement de mot de passe : les autres sessions sont fermées, et c'est tracé.
        JsonNode moi = json.readTree(mvc.perform(get("/api/auth/moi").header("Authorization", caissier))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals("CAISSIER", moi.get("role").asText());
        assertEquals("Clinique Modes", moi.get("structure").asText());
        String autreSession = connexion("caisse-modes@matrice.test", "mot-de-passe-caisse-modes");
        mvc.perform(put("/api/auth/mot-de-passe").header("Authorization", caissier).contentType(MediaType.APPLICATION_JSON)
            .content("{\"ancienMotDePasse\":\"faux\",\"nouveauMotDePasse\":\"un-nouveau-mot-de-passe\"}")).andExpect(status().isBadRequest());
        JsonNode change = json.readTree(envoyer(caissier, put("/api/auth/mot-de-passe"),
            "{\"ancienMotDePasse\":\"mot-de-passe-caisse-modes\",\"nouveauMotDePasse\":\"un-nouveau-mot-de-passe\"}"));
        mvc.perform(get("/api/auth/permissions").header("Authorization", autreSession)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/permissions").header("Authorization", "Bearer " + change.get("token").asText())).andExpect(status().isOk());
        String journal = mvc.perform(get("/api/journal").param("objet", "COMPTE").header("Authorization", admin))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(journal.contains("Mot de passe changé par la personne elle-même") && journal.contains("MODE_PAIEMENT_AJOUTE")
            && !journal.contains("un-nouveau-mot-de-passe"), journal);
    }

    @Test
    void rapportMensuelSnisValidationEtExportDhis2() throws Exception {
        String plateforme = plateforme();
        String admin = creerEtablissement(plateforme, "CSCom Rapport", "direction@rapport.test");
        long service = json.readTree(envoyer(admin, post("/api/admin/departement/creer"), "{\"nom\":\"Accueil\"}")).get("id").asLong();
        String caissier = personnel(admin, service, "CAISSIER", "caisse-rma", null);
        java.time.YearMonth courant = java.time.YearMonth.now(java.time.ZoneId.of("Africa/Bamako"));
        String precedent = courant.minusMonths(1).toString();

        JsonNode rapport = json.readTree(mvc.perform(get("/api/rapports/mensuel?mois=" + precedent).header("Authorization", admin))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals("BROUILLON", rapport.get("statut").asText(), rapport.toString());
        assertTrue(rapport.get("sections").size() >= 3);
        mvc.perform(get("/api/rapports/mensuel").header("Authorization", caissier)).andExpect(status().isForbidden());

        // On ne valide pas le mois en cours ; le mois passé se valide une fois, puis se transmet.
        mvc.perform(post("/api/rapports/mensuel/" + courant + "/valider").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
            .content("{}")).andExpect(status().isBadRequest());
        JsonNode valide = json.readTree(envoyer(admin, post("/api/rapports/mensuel/" + precedent + "/valider"), "{\"commentaire\":\"RAS\"}"));
        assertEquals("VALIDE", valide.get("statut").asText());
        mvc.perform(post("/api/rapports/mensuel/" + precedent + "/valider").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
            .content("{}")).andExpect(status().isConflict());
        assertEquals("TRANSMIS", json.readTree(envoyer(admin, post("/api/rapports/mensuel/" + precedent + "/transmis"), "{}")).get("statut").asText());

        // Export DHIS2 : il faut l'identifiant de la structure, puis seuls les indicateurs mis en correspondance partent.
        mvc.perform(get("/api/rapports/mensuel/" + precedent + "/dhis2").header("Authorization", admin)).andExpect(status().isBadRequest());
        mvc.perform(put("/api/rapports/parametres").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
            .content("{\"orgUnit\":\"court\"}")).andExpect(status().isBadRequest());
        envoyer(admin, put("/api/rapports/parametres"), "{\"orgUnit\":\"Ab12345678C\",\"dataSet\":\"Ds12345678X\",\"populationAire\":12000,"
            + "\"correspondances\":{\"CC_TOTAL\":\"De12345678A.Co12345678B\"}}");
        JsonNode dvs = json.readTree(mvc.perform(get("/api/rapports/mensuel/" + precedent + "/dhis2").header("Authorization", admin))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals("Ab12345678C", dvs.get("orgUnit").asText());
        assertEquals(1, dvs.get("dataValues").size(), dvs.toString());
        assertEquals("Co12345678B", dvs.get("dataValues").get(0).get("categoryOptionCombo").asText());
        String csv = mvc.perform(get("/api/rapports/mensuel/" + precedent + "/csv").header("Authorization", admin))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(csv.contains("CC_TOTAL"), csv);
    }

    @Test
    void vaccinationCarnetDosesRetardsEtRelances() throws Exception {
        String plateforme = plateforme();
        String admin = creerEtablissement(plateforme, "CSCom Vaccination", "direction@vaccin.test");
        long service = json.readTree(envoyer(admin, post("/api/admin/departement/creer"), "{\"nom\":\"PEV\"}")).get("id").asLong();
        String infirmier = personnel(admin, service, "INFIRMIER", "infirmier-pev", null);
        String caissier = personnel(admin, service, "CAISSIER", "caisse-pev", null);
        java.time.LocalDate aujourdhui = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Bamako"));
        java.time.LocalDate naissance = aujourdhui.minusDays(200);
        long enfant = json.readTree(mvc.perform(multipart("/api/medecin/patients/ajouter")
                .param("nom", "Coulibaly").param("prenom", "Awa").param("phone", "76001122").param("email", "")
                .param("sexe", "Femme").param("adresse", "Sikasso").param("age", "0").param("dateNaissance", naissance.toString())
                .header("Authorization", admin))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)).get("id").asLong();
        String base = "/api/vaccination/patients/" + enfant;

        // Le calendrier du PEV du Mali est créé au premier accès ; la caisse n'a pas accès à la vaccination.
        JsonNode calendrier = json.readTree(mvc.perform(get("/api/vaccination/calendrier").header("Authorization", infirmier))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertTrue(calendrier.size() >= 20, calendrier.toString());
        mvc.perform(get(base + "/carnet").header("Authorization", caissier)).andExpect(status().isForbidden());

        // BCG avec lot ; sans lot, refusé ; Penta 2 trop tôt après Penta 1, refusé.
        mvc.perform(post(base + "/doses").header("Authorization", infirmier).contentType(MediaType.APPLICATION_JSON)
            .content("{\"code\":\"BCG\",\"le\":\"" + naissance.plusDays(1) + "\"}")).andExpect(status().isBadRequest());
        envoyer(infirmier, post(base + "/doses"), "{\"code\":\"BCG\",\"le\":\"" + naissance.plusDays(1) + "\",\"lot\":\"B123\"}");
        mvc.perform(post(base + "/doses").header("Authorization", infirmier).contentType(MediaType.APPLICATION_JSON)
            .content("{\"code\":\"PENTA2\",\"le\":\"" + naissance.plusDays(75) + "\",\"lot\":\"P1\"}")).andExpect(status().isBadRequest());
        envoyer(infirmier, post(base + "/doses"), "{\"code\":\"PENTA1\",\"le\":\"" + naissance.plusDays(45) + "\",\"lot\":\"P1\"}");
        mvc.perform(post(base + "/doses").header("Authorization", infirmier).contentType(MediaType.APPLICATION_JSON)
            .content("{\"code\":\"PENTA2\",\"le\":\"" + naissance.plusDays(60) + "\",\"lot\":\"P1\"}")).andExpect(status().isBadRequest());
        envoyer(infirmier, post(base + "/doses"), "{\"code\":\"PENTA2\",\"le\":\"" + naissance.plusDays(75) + "\",\"lot\":\"P2\"}");
        JsonNode carnet = json.readTree(envoyer(infirmier, post(base + "/doses"), "{\"code\":\"PCV1\",\"lot\":\"PC9\",\"strategie\":\"AVANCEE\"}"));
        java.util.Map<String, String> statut = new java.util.HashMap<>();
        carnet.get("calendrier").forEach(e -> statut.put(e.get("code").asText(), e.get("statut").asText()));
        assertEquals("FAIT", statut.get("PENTA2"), carnet.toString());
        assertEquals("EN_RETARD", statut.get("PENTA3"));
        assertEquals("HORS_DELAI", statut.get("VPO0"));
        assertEquals("A_VENIR", statut.get("RR1"));
        assertFalse(carnet.get("completementVaccine").asBoolean());

        // On n'annule pas Penta 1 tant que Penta 2 est enregistré.
        long penta1 = 0;
        for (JsonNode e : carnet.get("calendrier")) if ("PENTA1".equals(e.get("code").asText())) penta1 = e.get("faite").get("id").asLong();
        mvc.perform(post("/api/vaccination/doses/" + penta1 + "/annuler").header("Authorization", infirmier).contentType(MediaType.APPLICATION_JSON)
            .content("{\"motif\":\"Erreur de saisie\"}")).andExpect(status().isConflict());

        // L'enfant est dans la liste des retards, et même des perdus de vue (Penta 3 attendu depuis plus de 90 jours).
        JsonNode suivi = json.readTree(mvc.perform(get("/api/vaccination/suivi?filtre=PERDUS").header("Authorization", infirmier))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(1, suivi.get("lignes").size(), suivi.toString());
        mvc.perform(post(base + "/relances").header("Authorization", infirmier).contentType(MediaType.APPLICATION_JSON)
            .content("{\"moyen\":\"APPEL\",\"resultat\":\"RDV_PRIS\"}")).andExpect(status().isBadRequest());
        JsonNode relance = json.readTree(envoyer(infirmier, post(base + "/relances"),
            "{\"moyen\":\"APPEL\",\"resultat\":\"RDV_PRIS\",\"rendezVous\":\"" + aujourdhui.plusDays(2) + "\",\"note\":\"La mère viendra jeudi\"}"));
        assertEquals(1, relance.get("relances").size());

        // Hors connexion : la relance saisie il y a 2 heures est envoyée deux fois au retour du réseau ; elle n'est créée qu'une fois,
        // à l'heure réelle de la saisie.
        String cle = java.util.UUID.randomUUID().toString();
        java.time.Instant ilYa2h = java.time.Instant.now().minus(java.time.Duration.ofHours(2));
        for (int i = 0; i < 2; i++) {
            var r = mvc.perform(post(base + "/relances").header("Authorization", infirmier).header("Idempotency-Key", cle).header("X-Saisi-Le", ilYa2h.toString())
                    .contentType(MediaType.APPLICATION_JSON).content("{\"moyen\":\"SMS\",\"resultat\":\"JOINT\"}"))
                .andExpect(status().isOk()).andReturn().getResponse();
            if (i == 1) assertEquals("true", r.getHeader("Idempotent-Replay"));
        }
        JsonNode apres = json.readTree(mvc.perform(get(base + "/carnet").header("Authorization", infirmier))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(2, apres.get("relances").size(), apres.toString());
        java.time.Instant le = java.time.Instant.parse(apres.get("relances").get(1).get("le").asText());
        assertTrue(java.time.Duration.between(le, ilYa2h).abs().toSeconds() < 5, le + " / " + ilYa2h);

        // Chiffres du mois : le Pneumo 1 du jour compte chez les moins de 12 mois, en stratégie avancée.
        JsonNode tableau = json.readTree(mvc.perform(get("/api/vaccination/tableau").header("Authorization", infirmier))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        long pcv1 = 0;
        for (JsonNode l : tableau.get("doses")) if ("PCV1".equals(l.get("code").asText())) pcv1 = l.get("moins12Mois").asLong();
        assertEquals(1, pcv1, tableau.toString());
        assertEquals(1, tableau.get("dosesAvancee").asLong());
    }

    @Test
    void clotureDeCaisseAvecBilletageEcartSignatureEtVisa() throws Exception {
        String plateforme = plateforme();
        String admin = creerEtablissement(plateforme, "Clinique Cloture", "direction@cloture.test");
        long service = json.readTree(envoyer(admin, post("/api/admin/departement/creer"), "{\"nom\":\"Caisse\"}")).get("id").asLong();
        String caissier = personnel(admin, service, "CAISSIER", "caisse-cloture", null);
        long motif = json.readTree(envoyer(admin, post("/api/medecin/motifconsultation/Creer"), "{\"nom\":\"Consultation\",\"prix\":5000}")).get("id").asLong();
        long[] recus = new long[2];
        for (int i = 0; i < 2; i++) {
            long patient = json.readTree(mvc.perform(multipart("/api/medecin/patients/ajouter")
                    .param("nom", "Traore").param("prenom", "P" + i).param("phone", "7022334" + i).param("email", "")
                    .param("sexe", "Homme").param("adresse", "Bamako").param("age", "40").header("Authorization", caissier))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)).get("id").asLong();
            envoyer(caissier, post("/api/receptionniste/ticket/Creer"),
                "{\"description\":\"\",\"tel\":\"7022334" + i + "\",\"patientId\":" + patient + ",\"motifConsultation\":{\"id\":" + motif + "}}");
            JsonNode du = json.readTree(mvc.perform(get("/api/caisse/patients/" + patient).header("Authorization", caissier))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)).get("dettes").get(0);
            recus[i] = json.readTree(envoyer(caissier, post("/api/caisse/patients/" + patient + "/encaissements"),
                "{\"mode\":\"ESPECES\",\"reference\":\"" + java.util.UUID.randomUUID() + "\",\"lignes\":[{\"source\":\"" + du.get("source").asText()
                    + "\",\"id\":" + du.get("id").asLong() + ",\"montant\":5000}]}")).get("id").asLong();
        }
        // La caisse s'est ouverte au premier encaissement : 10 000 F d'espèces attendus.
        JsonNode courante = json.readTree(mvc.perform(get("/api/caisse/sessions/courante").header("Authorization", caissier))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        JsonNode session = courante.get("session");
        assertEquals(10000, session.get("attenduEspeces").asLong(), courante.toString());
        assertTrue(session.get("ouvertureAutomatique").asBoolean());
        long id = session.get("id").asLong();
        String signature = "data:image/png;base64," + "A".repeat(400);

        // Il manque 500 F : sans explication, la clôture est refusée ; ni signature, ni caissier d'un autre.
        String billetage = "{\"B5000\":1,\"B2000\":2,\"P500\":1}";
        mvc.perform(post("/api/caisse/sessions/" + id + "/cloturer").header("Authorization", caissier).contentType(MediaType.APPLICATION_JSON)
            .content("{\"billetage\":" + billetage + ",\"signature\":\"" + signature + "\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/caisse/sessions/" + id + "/cloturer").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
            .content("{\"billetage\":" + billetage + ",\"justification\":\"Erreur de monnaie rendue\",\"signature\":\"" + signature + "\"}")).andExpect(status().isForbidden());
        JsonNode close = json.readTree(envoyer(caissier, post("/api/caisse/sessions/" + id + "/cloturer"),
            "{\"billetage\":" + billetage + ",\"justification\":\"Erreur de monnaie rendue au patient\",\"fondLaisse\":2000,\"signature\":\"" + signature + "\"}"));
        assertEquals(-500, close.get("ecartEspeces").asLong(), close.toString());
        assertEquals(7500, close.get("versement").asLong());
        assertEquals("CLOTUREE", close.get("statut").asText());

        // Après la clôture : le caissier ne peut plus annuler un reçu de la session, la direction si.
        mvc.perform(post("/api/caisse/recus/" + recus[0] + "/annuler").header("Authorization", caissier).contentType(MediaType.APPLICATION_JSON)
            .content("{\"motif\":\"Erreur\"}")).andExpect(status().isForbidden());
        // Le visa d'une clôture avec écart exige un commentaire ; le caissier ne vise pas.
        mvc.perform(post("/api/caisse/sessions/" + id + "/viser").header("Authorization", caissier).contentType(MediaType.APPLICATION_JSON)
            .content("{\"commentaire\":\"ok\"}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/caisse/sessions/" + id + "/viser").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
            .content("{}")).andExpect(status().isBadRequest());
        JsonNode vise = json.readTree(envoyer(admin, post("/api/caisse/sessions/" + id + "/viser"), "{\"commentaire\":\"Retenue de 500 F\"}"));
        assertEquals("VISEE", vise.get("statut").asText());
        mvc.perform(post("/api/caisse/recus/" + recus[0] + "/annuler").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
            .content("{\"motif\":\"Erreur constatée par la direction\"}")).andExpect(status().isOk());
        // L'annulation est bien enregistrée : relue après coup, et la dette du patient réapparaît.
        JsonNode annule = json.readTree(mvc.perform(get("/api/caisse/recus/" + recus[0]).header("Authorization", admin))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertFalse(annule.get("annuleLe").isNull(), annule.toString());

        // Prochaine ouverture : le fond laissé (2 000 F) est proposé.
        JsonNode suivante = json.readTree(mvc.perform(get("/api/caisse/sessions/courante").header("Authorization", caissier))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertTrue(suivante.get("session").isNull(), suivante.toString());
        assertEquals(2000, suivante.get("fondPropose").asLong());
        JsonNode liste = json.readTree(mvc.perform(get("/api/caisse/sessions").header("Authorization", admin))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(1, liste.get("sessions").asInt(), liste.toString());
        assertEquals(-500, liste.get("ecartEspeces").asLong());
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
            .param("departementId", String.valueOf(service)).param("motDePasse", "depart-donne-a-" + identifiant);
        if (droits != null) requete.param("permissions", droits);
        mvc.perform(requete).andExpect(status().isCreated());
        return choisirMotDePasse(identifiant + "@matrice.test", "depart-donne-a-" + identifiant, "mot-de-passe-" + identifiant);
    }

    private String patient(String identifiant, String provisoire) throws Exception { return choisirMotDePasse(identifiant, provisoire, "patiente-matrice-2026"); }

    /** Première connexion : le mot de passe donné par la clinique ne sert qu'à choisir le sien. */
    private String choisirMotDePasse(String identifiant, String provisoire, String choisi) throws Exception {
        String jeton = connexion(identifiant, provisoire);
        String r = mvc.perform(put("/api/auth/mot-de-passe").header("Authorization", jeton).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("ancienMotDePasse", provisoire, "nouveauMotDePasse", choisi))))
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
