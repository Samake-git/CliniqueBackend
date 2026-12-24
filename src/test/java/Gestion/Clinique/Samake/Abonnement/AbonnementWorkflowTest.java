package Gestion.Clinique.Samake.Abonnement;

import Gestion.Clinique.Samake.SecurityConfig.PlatformPrincipal;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:abonnement;MODE=MySQL", "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop", "keneyaso.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
    "keneyaso.admin.email=", "keneyaso.admin.password=",
    "keneyaso.paiement.mobile-money.mode=simulation",
    "keneyaso.paiement.mobile-money.secret-notification=" + AbonnementWorkflowTest.SECRET,
    "keneyaso.abonnement.echeancier.actif=false"
})
@AutoConfigureMockMvc
@org.springframework.test.context.TestExecutionListeners(org.springframework.test.context.support.DependencyInjectionTestExecutionListener.class)
class AbonnementWorkflowTest {
    static final String SECRET = "secret-de-test-pour-les-notifications-operateur";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired ReglesAbonnement regles;
    private final PlatformPrincipal plateforme = new PlatformPrincipal("platform@example.test");

    @AfterEach
    void horlogeReelle() { regles.utiliserHorloge(Clock.system(ReglesAbonnement.BAMAKO)); }

    private void dater(LocalDate jour) {
        regles.utiliserHorloge(Clock.fixed(jour.atStartOfDay(ReglesAbonnement.BAMAKO).toInstant(), ReglesAbonnement.BAMAKO));
    }

    private JsonNode lire(ResultActions resultat) throws Exception {
        return json.readTree(resultat.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private void tarif(String module, long montant) throws Exception {
        mvc.perform(put("/api/plateforme/structures/tarifs/" + module).with(user(plateforme))
            .contentType(MediaType.APPLICATION_JSON).content("{\"montantMensuel\":" + montant + "}")).andExpect(status().isOk());
    }

    private static int postes;

    /** Chaque structure s'inscrit depuis son propre poste : la limite par poste a son propre test (AvantDeploiementTest). */
    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder inscription() {
        String adresse = "198.51.100." + (++postes % 250 + 1);
        return post("/api/auth/inscription-structure").with(r -> { r.setRemoteAddr(adresse); return r; });
    }

    private String inscrire(String nom, String email) throws Exception {
        mvc.perform(inscription().contentType(MediaType.APPLICATION_JSON)
            .content("{\"nom\":\"" + nom + "\",\"email\":\"" + email + "\",\"password\":\"password-test-12345\"}"))
            .andExpect(status().isCreated());
        JsonNode login = lire(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + email + "\",\"password\":\"password-test-12345\"}")).andExpect(status().isOk()));
        return "Bearer " + login.get("token").asText();
    }

    private ResultActions poster(String jeton, String url, String corps) throws Exception {
        return mvc.perform(post(url).header("Authorization", jeton).contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    private static JsonNode module(JsonNode abonnement, String code) {
        for (JsonNode module : abonnement.get("modules")) if (module.get("code").asText().equals(code)) return module;
        throw new AssertionError(code);
    }

    @Test
    void parcoursCompletSouscriptionPaiementActivationResiliationRenouvellement() throws Exception {
        tarif("ACCUEIL", 20_000);
        tarif("LABORATOIRE", 30_000);
        String admin = inscrire("Clinique Abonnée", "abonnee@example.test");
        LocalDate aujourdhui = regles.aujourdhui();

        JsonNode vue = lire(mvc.perform(get("/api/abonnement").header("Authorization", admin)).andExpect(status().isOk()));
        assertEquals("SANS_MODULE", vue.get("etat").asText());
        assertFalse(vue.get("abonnementEnCours").asBoolean());
        assertTrue(vue.get("mobileMoneyDisponible").asBoolean());
        assertEquals("DISPONIBLE", module(vue, "LABORATOIRE").get("statut").asText());
        mvc.perform(get("/api/laboratoire/demandes").header("Authorization", admin)).andExpect(status().isForbidden());
        poster(admin, "/api/abonnement/modules/LABORATOIRE/activation", "").andExpect(status().isConflict());

        // Souscription de 3 mois : facture, rien n'est activé avant le paiement.
        JsonNode facture = lire(poster(admin, "/api/abonnement/renouvellement",
            "{\"mois\":3,\"modules\":[\"ACCUEIL\",\"LABORATOIRE\"]}").andExpect(status().isCreated()));
        assertEquals("SOUSCRIPTION", facture.get("nature").asText());
        assertEquals(150_000, facture.get("montantTtc").asLong());
        assertTrue(facture.get("numero").asText().startsWith("FA-"));
        long factureId = facture.get("id").asLong();
        poster(admin, "/api/abonnement/factures/" + factureId + "/paiements", "{\"operateur\":\"ORANGE_MONEY\",\"telephone\":\"12\"}")
            .andExpect(status().isBadRequest()).andExpect(jsonPath("detail").exists());
        JsonNode paiement = lire(poster(admin, "/api/abonnement/factures/" + factureId + "/paiements",
            "{\"operateur\":\"ORANGE_MONEY\",\"telephone\":\"+223 70 00 00 01\"}").andExpect(status().isCreated()));
        assertEquals("EN_ATTENTE", paiement.get("statut").asText());
        assertEquals("•••• 0001", paiement.get("telephone").asText());
        long paiementId = paiement.get("id").asLong();
        poster(admin, "/api/abonnement/factures/" + factureId + "/paiements",
            "{\"operateur\":\"MOOV_MONEY\",\"telephone\":\"65000001\"}").andExpect(status().isConflict());
        mvc.perform(get("/api/laboratoire/demandes").header("Authorization", admin)).andExpect(status().isForbidden());

        // Validation sur le téléphone : les modules s'ouvrent, le reçu est émis.
        JsonNode confirme = lire(poster(admin, "/api/abonnement/paiements/" + paiementId + "/simulation", "{\"accepte\":true}")
            .andExpect(status().isOk()));
        assertEquals("REUSSI", confirme.get("statut").asText());
        assertTrue(confirme.get("recuNumero").asText().startsWith("RC-"));
        LocalDate echeance = aujourdhui.plusMonths(3).minusDays(1);
        assertTrue(confirme.get("effet").asText().contains("souscrit"));
        mvc.perform(get("/api/laboratoire/demandes").header("Authorization", admin)).andExpect(status().isOk());
        mvc.perform(get("/api/abonnement/paiements/" + paiementId + "/recu").header("Authorization", admin))
            .andExpect(status().isOk()).andExpect(jsonPath("facture.resume.statut").value("PAYEE"));
        vue = lire(mvc.perform(get("/api/abonnement").header("Authorization", admin)));
        assertEquals("ACTIF", vue.get("etat").asText());
        assertEquals(echeance.toString(), vue.get("jusquau").asText());
        assertEquals(50_000, vue.get("coutMensuel").asLong());

        // Une autre structure ne voit ni la facture ni le paiement.
        String autre = inscrire("Autre centre", "autre@example.test");
        mvc.perform(get("/api/abonnement/factures/" + factureId).header("Authorization", autre)).andExpect(status().isNotFound());
        mvc.perform(get("/api/abonnement/paiements/" + paiementId).header("Authorization", autre)).andExpect(status().isNotFound());

        // Ajout d'un module au prorata jusqu'à l'échéance commune.
        poster(admin, "/api/abonnement/modules/PHARMACIE/activation", "").andExpect(status().isConflict());
        tarif("PHARMACIE", 10_000);
        JsonNode activation = lire(poster(admin, "/api/abonnement/modules/PHARMACIE/activation", "").andExpect(status().isCreated()));
        long jours = ChronoUnit.DAYS.between(aujourdhui, echeance) + 1;
        assertEquals(Math.ceilDiv(10_000 * jours, 30), activation.get("montantTtc").asLong());
        assertEquals("ACTIVATION_EN_ATTENTE", module(lire(mvc.perform(get("/api/abonnement").header("Authorization", admin))),
            "PHARMACIE").get("statut").asText());

        // Résiliation : effet à la fin de la période payée ; le dernier module ne peut pas être résilié.
        JsonNode resiliation = lire(poster(admin, "/api/abonnement/modules/LABORATOIRE/resiliation", "").andExpect(status().isCreated()));
        assertEquals(echeance.plusDays(1).toString(), resiliation.get("dateEffet").asText());
        poster(admin, "/api/abonnement/modules/ACCUEIL/resiliation", "").andExpect(status().isConflict());
        mvc.perform(get("/api/laboratoire/demandes").header("Authorization", admin)).andExpect(status().isOk());

        // J-15 : facture de renouvellement (mêmes durée et modules, hors module résilié), rappel unique, activation impayée close.
        dater(echeance.minusDays(15));
        JsonNode rapport = lire(mvc.perform(post("/api/plateforme/abonnements/echeances").with(user(plateforme))).andExpect(status().isOk()));
        assertTrue(rapport.get("facturesGenerees").asInt() >= 1);
        assertTrue(rapport.get("rappelsEnvoyes").asInt() >= 1);
        assertTrue(rapport.get("activationsExpirees").asInt() >= 1);
        JsonNode encore = lire(mvc.perform(post("/api/plateforme/abonnements/echeances").with(user(plateforme))));
        assertEquals(0, encore.get("facturesGenerees").asInt());
        assertEquals(0, encore.get("rappelsEnvoyes").asInt());
        vue = lire(mvc.perform(get("/api/abonnement").header("Authorization", admin)));
        assertEquals("A_RENOUVELER", vue.get("etat").asText());
        assertEquals("DISPONIBLE", module(vue, "PHARMACIE").get("statut").asText());
        JsonNode renouvellement = vue.get("facturesOuvertes").get(0);
        assertEquals("RENOUVELLEMENT", renouvellement.get("nature").asText());
        assertEquals(3, renouvellement.get("mois").asInt());
        assertEquals(60_000, renouvellement.get("montantTtc").asLong());
        assertEquals(1, vue.get("rappels").size());

        // Règlement reçu par virement, saisi par la plateforme.
        String url = "/api/plateforme/abonnements/factures/" + renouvellement.get("id").asLong() + "/reglements";
        mvc.perform(post(url).with(user(plateforme)).contentType(MediaType.APPLICATION_JSON)
            .content("{\"moyen\":\"VIREMENT\",\"montant\":1000,\"reference\":\"VIR-1\"}")).andExpect(status().isBadRequest());
        JsonNode reglement = lire(mvc.perform(post(url).with(user(plateforme)).contentType(MediaType.APPLICATION_JSON)
            .content("{\"moyen\":\"VIREMENT\",\"montant\":60000,\"reference\":\"VIR-1\"}")).andExpect(status().isCreated()));
        assertEquals("REUSSI", reglement.get("statut").asText());
        LocalDate nouvelleEcheance = echeance.plusDays(1).plusMonths(3).minusDays(1);
        assertTrue(reglement.get("effet").asText().contains("prolongé"));
        // Les écrans de la plateforme : liste, détail et anomalies ; fermés à l'administrateur de la structure.
        String plat = "/api/plateforme/abonnements/";
        mvc.perform(get(plat + "factures").with(user(plateforme))).andExpect(status().isOk());
        mvc.perform(get(plat + "factures/" + renouvellement.get("id").asLong()).with(user(plateforme))).andExpect(status().isOk());
        mvc.perform(get(plat + "anomalies").with(user(plateforme))).andExpect(status().isOk());
        mvc.perform(get(plat + "moyens-paiement").with(user(plateforme))).andExpect(status().isOk());
        for (String page : new String[] {"factures", "anomalies", "moyens-paiement"})
            mvc.perform(get(plat + page).header("Authorization", admin)).andExpect(status().isForbidden());

        // Lendemain de l'ancienne échéance : la résiliation s'applique, le reste continue.
        dater(echeance.plusDays(1));
        mvc.perform(post("/api/plateforme/abonnements/echeances").with(user(plateforme))).andExpect(status().isOk())
            .andExpect(jsonPath("resiliationsAppliquees").value(1));
        vue = lire(mvc.perform(get("/api/abonnement").header("Authorization", admin)));
        assertEquals(nouvelleEcheance.toString(), vue.get("jusquau").asText());
        assertEquals("DISPONIBLE", module(vue, "LABORATOIRE").get("statut").asText());
        assertEquals("ACTIF", module(vue, "ACCUEIL").get("statut").asText());
        mvc.perform(get("/api/laboratoire/demandes").header("Authorization", admin)).andExpect(status().isForbidden());
        mvc.perform(get("/api/caisse/tickets").header("Authorization", admin)).andExpect(status().isOk());

        JsonNode historique = lire(mvc.perform(get("/api/abonnement/factures").header("Authorization", admin)));
        assertTrue(historique.size() >= 3);
    }

    @Test
    void notificationOperateurSigneeConfirmeEtRejetteLesFaux() throws Exception {
        tarif("ACCUEIL", 20_000);
        String admin = inscrire("Centre notifié", "notifie@example.test");
        long factureId = lire(poster(admin, "/api/abonnement/renouvellement", "{\"mois\":1,\"modules\":[\"ACCUEIL\"]}")
            .andExpect(status().isCreated())).get("id").asLong();
        JsonNode paiement = lire(poster(admin, "/api/abonnement/factures/" + factureId + "/paiements",
            "{\"operateur\":\"MOOV_MONEY\",\"telephone\":\"65 00 00 02\"}").andExpect(status().isCreated()));
        String corps = "{\"referenceInterne\":\"" + paiement.get("referenceInterne").asText()
            + "\",\"statut\":\"REUSSI\",\"referenceOperateur\":\"MOOV-42\",\"montant\":20000}";

        mvc.perform(post("/api/paiements/notifications/mobile-money").contentType(MediaType.APPLICATION_JSON).content(corps))
            .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/paiements/notifications/mobile-money").header("X-Keneyaso-Signature", "00")
            .contentType(MediaType.APPLICATION_JSON).content(corps)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/caisse/tickets").header("Authorization", admin)).andExpect(status().isForbidden());

        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String signature = HexFormat.of().formatHex(mac.doFinal(corps.getBytes(StandardCharsets.UTF_8)));
        for (int i = 0; i < 2; i++) // rejouée : sans effet de plus
            mvc.perform(post("/api/paiements/notifications/mobile-money").header("X-Keneyaso-Signature", signature)
                .contentType(MediaType.APPLICATION_JSON).content(corps)).andExpect(status().isNoContent());
        mvc.perform(get("/api/abonnement/paiements/" + paiement.get("id").asLong()).header("Authorization", admin))
            .andExpect(jsonPath("statut").value("REUSSI")).andExpect(jsonPath("referenceOperateur").value("MOOV-42"));
        mvc.perform(get("/api/caisse/tickets").header("Authorization", admin)).andExpect(status().isOk());
    }

    @Test
    void lePersonnelNonAdministrateurEtLaPlateformeNeGerentPasLAbonnementDUneStructure() throws Exception {
        mvc.perform(get("/api/abonnement").with(user(plateforme))).andExpect(status().isForbidden());
        mvc.perform(get("/api/abonnement")).andExpect(status().isUnauthorized());
    }

    @Test
    void lApplicationPatientNeVoitQueLesServicesOuvertsDeSonEtablissement() throws Exception {
        tarif("ACCUEIL", 20_000);
        tarif("CONSULTATIONS", 20_000);
        String admin = inscrire("Clinique Patients", "patients@example.test");
        payer(admin, lire(poster(admin, "/api/abonnement/renouvellement", "{\"mois\":1,\"modules\":[\"ACCUEIL\"]}")
            .andExpect(status().isCreated())).get("id").asLong(), "65000002");
        mvc.perform(multipart("/api/admin/ajouter/Patient").header("Authorization", admin)
                .param("nom", "Traore").param("prenom", "Awa").param("username", "awa.traore")
                .param("motDePasse", "password-patient-123").param("phone", "70000002")
                .param("email", "awa@example.test").param("sexe", "F").param("adresse", "Bamako")
                .param("age", "30").param("poids", "60").param("ethenie", "-"))
            .andExpect(status().is2xxSuccessful());
        JsonNode pagePatients = lire(mvc.perform(get("/api/medecin/patients/page").param("q", "AWA TRA").param("taille", "500")
            .header("Authorization", admin)).andExpect(status().isOk()));
        assertEquals(1, pagePatients.get("total").asLong());
        assertEquals(100, pagePatients.get("taille").asInt(), "la taille de page est bornée");
        assertEquals("Traore", pagePatients.get("contenu").get(0).get("nom").asText());
        assertEquals(0, lire(mvc.perform(get("/api/medecin/patients/page").param("q", "100%_x").header("Authorization", admin)))
            .get("total").asLong(), "les caractères spéciaux sont pris littéralement");
        JsonNode personnel = lire(mvc.perform(get("/api/admin/utilisateurs/page").header("Authorization", admin))
            .andExpect(status().isOk()));
        assertTrue(personnel.get("total").asLong() >= 1, "le compte administrateur figure dans l'annuaire");
        assertEquals(0, lire(mvc.perform(get("/api/admin/utilisateurs/page").param("q", "awa")
            .header("Authorization", admin))).get("total").asLong(), "les patients ne sont pas du personnel");
        mvc.perform(get("/api/receptionniste/ticket/page").param("q", "awa").header("Authorization", admin))
            .andExpect(status().isOk()).andExpect(jsonPath("total").value(0));
        mvc.perform(get("/api/medecin/Consultation/page").header("Authorization", admin)).andExpect(status().isForbidden());
        JsonNode login = lire(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"awa@example.test\",\"password\":\"password-patient-123\"}")).andExpect(status().isOk()));
        String patient = "Bearer " + login.get("token").asText();

        JsonNode session = lire(mvc.perform(get("/api/patient/session").header("Authorization", patient)).andExpect(status().isOk()));
        assertEquals("Clinique Patients", session.get("etablissement").get("nom").asText());
        assertEquals(0, session.get("services").size(), "l'accueil est un service interne");
        assertFalse(session.get("servicesSuspendus").asBoolean());
        assertTrue(session.get("message").isNull());
        mvc.perform(get("/api/patient/consultations/afficher").header("Authorization", patient)).andExpect(status().isForbidden());

        // L'établissement ajoute les consultations : elles apparaissent dans l'application du patient.
        payer(admin, lire(poster(admin, "/api/abonnement/modules/CONSULTATIONS/activation", "")
            .andExpect(status().isCreated())).get("id").asLong(), "65000003");
        session = lire(mvc.perform(get("/api/patient/session").header("Authorization", patient)).andExpect(status().isOk()));
        assertEquals(1, session.get("services").size());
        assertEquals("Consultations", session.get("services").get(0).get("libelle").asText());
        mvc.perform(get("/api/patient/consultations/afficher").header("Authorization", patient)).andExpect(status().isOk());
        mvc.perform(get("/api/patient/session").header("Authorization", admin)).andExpect(status().isForbidden());
        for (String liste : new String[] {"/api/medecin/Consultation/page", "/api/medecin/prescriptions/page"})
            mvc.perform(get(liste).param("q", "traore").param("page", "-3").header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("page").value(0)).andExpect(jsonPath("total").value(0));
    }

    private void payer(String admin, long factureId, String telephone) throws Exception {
        long paiementId = lire(poster(admin, "/api/abonnement/factures/" + factureId + "/paiements",
            "{\"operateur\":\"MOOV_MONEY\",\"telephone\":\"" + telephone + "\"}").andExpect(status().isCreated())).get("id").asLong();
        poster(admin, "/api/abonnement/paiements/" + paiementId + "/simulation", "{\"accepte\":true}").andExpect(status().isOk());
    }

    @Test
    void laConsommationAuDelaDesUnitesInclusesEstFactureeLeMoisSuivant() throws Exception {
        mvc.perform(put("/api/plateforme/structures/tarifs/ACCUEIL").with(user(plateforme)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"montantMensuel\":10000,\"prixUnitaire\":500,\"franchiseMensuelle\":2}"))
            .andExpect(status().isOk()).andExpect(jsonPath("prixUnitaire").value(500)).andExpect(jsonPath("unites").value("tickets"));
        // Facturation uniquement à l'usage : forfait nul.
        mvc.perform(put("/api/plateforme/structures/tarifs/LABORATOIRE").with(user(plateforme)).contentType(MediaType.APPLICATION_JSON)
            .content("{\"montantMensuel\":0,\"prixUnitaire\":1000}")).andExpect(status().isOk());
        String admin = inscrire("Clinique Usage", "usage@example.test");
        payer(admin, lire(poster(admin, "/api/abonnement/renouvellement", "{\"mois\":1,\"modules\":[\"ACCUEIL\"]}")
            .andExpect(status().isCreated())).get("id").asLong(), "65000004");

        JsonNode vue = lire(mvc.perform(get("/api/abonnement").header("Authorization", admin)).andExpect(status().isOk()));
        assertEquals(500, module(vue, "ACCUEIL").get("usage").get("prixUnitaire").asLong());
        assertEquals(2, module(vue, "ACCUEIL").get("usage").get("franchiseMensuelle").asLong());
        assertTrue(module(vue, "PHARMACIE").get("usage").isNull());

        // Un module sans forfait s'active immédiatement : seule sa consommation sera facturée.
        JsonNode activation = lire(poster(admin, "/api/abonnement/modules/LABORATOIRE/activation", "").andExpect(status().isCreated()));
        assertEquals("PAYEE", activation.get("statut").asText());
        assertEquals(0, activation.get("montantTtc").asLong());
        mvc.perform(get("/api/laboratoire/demandes").header("Authorization", admin)).andExpect(status().isOk());

        long motif = lire(mvc.perform(post("/api/medecin/motifconsultation/Creer").header("Authorization", admin)
            .contentType(MediaType.APPLICATION_JSON).content("{\"nom\":\"Consultation générale\",\"prix\":5000}"))
            .andExpect(status().isCreated())).get("id").asLong();
        for (int i = 0; i < 3; i++) {
            poster(admin, "/api/receptionniste/ticket/Creer", "{\"description\":\"Ticket " + i + "\",\"tel\":\"70000000\","
                + "\"motifConsultation\":{\"id\":" + motif + "}}").andExpect(status().isCreated());
        }

        LocalDate aujourdhui = regles.aujourdhui();
        JsonNode releve = lire(mvc.perform(get("/api/abonnement/consommation").header("Authorization", admin)).andExpect(status().isOk()));
        assertTrue(releve.get("enCours").asBoolean());
        JsonNode accueil = null;
        for (JsonNode ligne : releve.get("lignes")) if (ligne.get("module").asText().equals("ACCUEIL")) accueil = ligne;
        assertNotNull(accueil);
        assertEquals(3, accueil.get("quantite").asLong());
        assertEquals(2, accueil.get("franchise").asLong());
        assertEquals(1, accueil.get("facturable").asLong());
        assertEquals(500, accueil.get("montant").asLong());
        assertEquals(500, releve.get("total").asLong(), "le laboratoire n'a rien consommé");
        assertEquals(3, releve.get("parJour").get(0).get("quantite").asLong());
        assertTrue(releve.get("facture").isNull());
        mvc.perform(get("/api/abonnement/consommation").param("mois", "décembre").header("Authorization", admin))
            .andExpect(status().isBadRequest());

        // Le mois suivant, l'échéancier facture le mois écoulé, une seule fois.
        dater(aujourdhui.plusMonths(1).withDayOfMonth(1));
        JsonNode rapport = lire(mvc.perform(post("/api/plateforme/abonnements/echeances").with(user(plateforme))).andExpect(status().isOk()));
        assertEquals(1, rapport.get("facturesConsommation").asInt());
        rapport = lire(mvc.perform(post("/api/plateforme/abonnements/echeances").with(user(plateforme))).andExpect(status().isOk()));
        assertEquals(0, rapport.get("facturesConsommation").asInt());

        JsonNode facture = null;
        for (JsonNode f : lire(mvc.perform(get("/api/abonnement/factures").header("Authorization", admin))))
            if (f.get("nature").asText().equals("CONSOMMATION")) facture = f;
        assertNotNull(facture);
        assertEquals(500, facture.get("montantTtc").asLong());
        assertEquals(aujourdhui.withDayOfMonth(1).toString(), facture.get("periodeDebut").asText());
        JsonNode detail = lire(mvc.perform(get("/api/abonnement/factures/" + facture.get("id").asLong()).header("Authorization", admin)));
        assertTrue(detail.get("lignes").get(0).get("designation").asText().contains("3 tickets, dont 2 incluses"));
        String mois = aujourdhui.toString().substring(0, 7);
        assertEquals(facture.get("id").asLong(), lire(mvc.perform(get("/api/abonnement/consommation").param("mois", mois)
            .header("Authorization", admin))).get("facture").get("id").asLong());

        long paiementId = lire(poster(admin, "/api/abonnement/factures/" + facture.get("id").asLong() + "/paiements",
            "{\"operateur\":\"ORANGE_MONEY\",\"telephone\":\"70000004\"}").andExpect(status().isCreated())).get("id").asLong();
        JsonNode regle = lire(poster(admin, "/api/abonnement/paiements/" + paiementId + "/simulation", "{\"accepte\":true}")
            .andExpect(status().isOk()));
        assertTrue(regle.get("effet").asText().startsWith("Consommation de "));
    }

    @Test
    void lInscriptionEnregistreLeTypeEtLesCoordonneesDeLEtablissement() throws Exception {
        mvc.perform(inscription().contentType(MediaType.APPLICATION_JSON)
                .content("{\"nom\":\"Centre Kayes\",\"email\":\"kayes@example.test\",\"password\":\"password-test-12345\","
                    + "\"typeStructure\":\"Garage\"}"))
            .andExpect(status().isBadRequest());
        mvc.perform(inscription().contentType(MediaType.APPLICATION_JSON)
                .content("{\"nom\":\"Centre Kayes\",\"email\":\"kayes@example.test\",\"password\":\"password-test-12345\","
                    + "\"typeStructure\":\"Centre de santé\",\"telephone\":\" +223 70 00 00 00 \",\"adresse\":\"Kayes\"}"))
            .andExpect(status().isCreated());
        JsonNode login = lire(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"kayes@example.test\",\"password\":\"password-test-12345\"}")).andExpect(status().isOk()));
        JsonNode structure = lire(mvc.perform(get("/api/structure").header("Authorization", "Bearer " + login.get("token").asText()))
            .andExpect(status().isOk()));
        assertEquals("Centre de santé", structure.get("typeStructure").asText());
        assertEquals("+223 70 00 00 00", structure.get("telephone").asText());
        assertEquals("Kayes", structure.get("adresse").asText());
    }

    @Test
    void lAdresseEMailNeTientPasCompteDesMajuscules() throws Exception {
        mvc.perform(inscription().contentType(MediaType.APPLICATION_JSON)
                .content("{\"nom\":\"Clinique Casse\",\"email\":\" Direction@Casse.TEST \",\"password\":\"password-test-12345\"}"))
            .andExpect(status().isCreated());
        for (String saisie : new String[]{"direction@casse.test", "Direction@Casse.TEST", " DIRECTION@casse.test "}) {
            mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"" + saisie + "\",\"password\":\"password-test-12345\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("email").value("direction@casse.test"));
        }
        mvc.perform(inscription().contentType(MediaType.APPLICATION_JSON)
                .content("{\"nom\":\"Clinique Casse bis\",\"email\":\"DIRECTION@casse.test\",\"password\":\"password-test-12345\"}"))
            .andExpect(status().isConflict());
    }

    @Test
    void laStructureDeclareSonPaiementEtKeneyasoValideApresVerification() throws Exception {
        long moyen = lire(mvc.perform(post("/api/plateforme/abonnements/moyens-paiement").with(user(plateforme))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"ORANGE_MONEY\",\"libelle\":\"Orange Money\",\"titulaire\":\"Keneyaso SARL\","
                    + "\"numero\":\"+223 70 00 00 01\",\"instructions\":\"Composez #144#\\nPayez le montant\",\"actif\":true}"))
            .andExpect(status().isCreated())).get("id").asLong();
        mvc.perform(post("/api/plateforme/abonnements/moyens-paiement").with(user(plateforme)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"VIREMENT\",\"libelle\":\"Ancien compte\",\"instructions\":\"x\",\"actif\":false}"))
            .andExpect(status().isCreated());
        mvc.perform(put("/api/plateforme/structures/tarifs/ACCUEIL").with(user(plateforme)).contentType(MediaType.APPLICATION_JSON)
            .content("{\"montantMensuel\":10000}")).andExpect(status().isOk());
        String admin = inscrire("Clinique Justificatif", "justificatif@example.test");
        long facture = lire(poster(admin, "/api/abonnement/renouvellement", "{\"mois\":1,\"modules\":[\"ACCUEIL\"]}")
            .andExpect(status().isCreated())).get("id").asLong();

        JsonNode moyens = lire(mvc.perform(get("/api/abonnement/moyens-paiement").header("Authorization", admin)).andExpect(status().isOk()));
        assertEquals(1, moyens.size(), "seuls les moyens actifs sont proposés");
        assertEquals("+223 70 00 00 01", moyens.get(0).get("numero").asText());

        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0};
        var recu = new org.springframework.mock.web.MockMultipartFile("justificatif", "recu.png", "image/png", png);
        var faux = new org.springframework.mock.web.MockMultipartFile("justificatif", "recu.png", "image/png", "<html>".getBytes());
        mvc.perform(multipart("/api/abonnement/factures/" + facture + "/declarations").file(faux)
                .param("moyenId", String.valueOf(moyen)).param("reference", "OM-123").header("Authorization", admin))
            .andExpect(status().isBadRequest());
        long premiere = lire(mvc.perform(multipart("/api/abonnement/factures/" + facture + "/declarations").file(recu)
                .param("moyenId", String.valueOf(moyen)).param("reference", "OM-123").header("Authorization", admin))
            .andExpect(status().isCreated()).andExpect(jsonPath("statut").value("A_VERIFIER"))).get("id").asLong();
        mvc.perform(multipart("/api/abonnement/factures/" + facture + "/declarations").file(recu)
                .param("moyenId", String.valueOf(moyen)).param("reference", "OM-124").header("Authorization", admin))
            .andExpect(status().isConflict());

        JsonNode file = lire(mvc.perform(get("/api/plateforme/abonnements/declarations").param("statut", "A_VERIFIER")
            .with(user(plateforme))).andExpect(status().isOk()));
        assertEquals("Clinique Justificatif", file.get(0).get("structureNom").asText());
        mvc.perform(get("/api/plateforme/abonnements/declarations/" + premiere + "/justificatif").with(user(plateforme)))
            .andExpect(status().isOk()).andExpect(content().contentType("image/png")).andExpect(content().bytes(png));

        mvc.perform(post("/api/plateforme/abonnements/declarations/" + premiere + "/refus").with(user(plateforme))
                .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"Montant non reçu\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("statut").value("REFUSEE"));
        long seconde = lire(mvc.perform(multipart("/api/abonnement/factures/" + facture + "/declarations").file(recu)
                .param("moyenId", String.valueOf(moyen)).param("reference", "OM-125").header("Authorization", admin))
            .andExpect(status().isCreated())).get("id").asLong();
        mvc.perform(post("/api/plateforme/abonnements/declarations/" + seconde + "/validation").with(user(plateforme)))
            .andExpect(status().isOk()).andExpect(jsonPath("statut").value("VALIDEE"));
        mvc.perform(post("/api/plateforme/abonnements/declarations/" + seconde + "/validation").with(user(plateforme)))
            .andExpect(status().isConflict());

        JsonNode vue = lire(mvc.perform(get("/api/abonnement").header("Authorization", admin)).andExpect(status().isOk()));
        assertEquals("ACTIF", vue.get("etat").asText());
        assertEquals(0, vue.get("facturesOuvertes").size());
        JsonNode miennes = lire(mvc.perform(get("/api/abonnement/declarations").header("Authorization", admin)));
        assertEquals("VALIDEE", miennes.get(0).get("statut").asText());
        assertEquals("Montant non reçu", miennes.get(1).get("motifRefus").asText());
    }

    @Test
    void telephoneMalien() {
        assertEquals("+22370000001", PaiementAbonnementService.normaliserTelephone("70 00 00 01"));
        assertEquals("+22376543210", PaiementAbonnementService.normaliserTelephone("00223 76-54-32-10"));
        assertThrows(RuntimeException.class, () -> PaiementAbonnementService.normaliserTelephone("+33612345678"));
        assertThrows(RuntimeException.class, () -> PaiementAbonnementService.normaliserTelephone("1234567"));
    }
}
