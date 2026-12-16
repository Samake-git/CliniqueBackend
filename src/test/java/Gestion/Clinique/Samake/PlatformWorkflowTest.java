package Gestion.Clinique.Samake;

import Gestion.Clinique.Samake.SecurityConfig.PlatformPrincipal;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.security.crypto.bcrypt.BCrypt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:platform;MODE=MySQL", "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop", "keneyaso.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
    "keneyaso.admin.email=", "keneyaso.admin.password="
})
@AutoConfigureMockMvc
@org.springframework.test.context.TestExecutionListeners(org.springframework.test.context.support.DependencyInjectionTestExecutionListener.class)
class PlatformWorkflowTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired Gestion.Clinique.Samake.Repository.StructureRepository structuresRepo;

    @DynamicPropertySource
    static void platformCredentials(DynamicPropertyRegistry properties) {
        properties.add("keneyaso.platform.email", () -> "platform@example.test");
        properties.add("keneyaso.platform.password-hash", () -> BCrypt.hashpw("test-platform-password", BCrypt.gensalt(4)));
        properties.add("keneyaso.platform.totp-secret", () -> SECRET);
    }

    /** Clé de test (Base32) et calcul RFC 6238 indépendant du code de production. */
    static final String SECRET = "JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP";

    static String code(long decalagePas) throws Exception {
        byte[] cle = new byte[SECRET.length() * 5 / 8];
        int bits = 0, tampon = 0, i = 0;
        for (char c : SECRET.toCharArray()) {
            tampon = (tampon << 5) | "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".indexOf(c);
            if ((bits += 5) >= 8) { bits -= 8; cle[i++] = (byte) (tampon >> bits); tampon &= (1 << bits) - 1; }
        }
        long pas = java.time.Instant.now().getEpochSecond() / 30 + decalagePas;
        javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA1");
        mac.init(new javax.crypto.spec.SecretKeySpec(cle, "HmacSHA1"));
        byte[] h = mac.doFinal(java.nio.ByteBuffer.allocate(8).putLong(pas).array());
        int o = h[h.length - 1] & 0xf;
        int v = java.nio.ByteBuffer.wrap(h, o, 4).getInt() & 0x7fffffff;
        return String.format("%06d", v % 1_000_000);
    }

    private String connexion(String code) {
        return "{\"email\":\"platform@example.test\",\"password\":\"test-platform-password\",\"codeVerification\":\"" + code + "\"}";
    }

    @Test
    void platformLoginOpensSubscriptionAreaWithoutOpeningClinicalData() throws Exception {
        // Sans code, avec un faux code : refus. Le bon code passe une fois, puis ne peut pas être rejoué.
        mvc.perform(post("/api/auth/plateforme").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"platform@example.test\",\"password\":\"test-platform-password\"}"))
            .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/plateforme").contentType(MediaType.APPLICATION_JSON).content(connexion("000000".equals(code(0)) ? "111111" : "000000")))
            .andExpect(status().isUnauthorized());
        String bon = code(0);
        String response = mvc.perform(post("/api/auth/plateforme").contentType(MediaType.APPLICATION_JSON).content(connexion(bon)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String token = "Bearer " + json.readTree(response).get("token").asText();
        mvc.perform(post("/api/auth/plateforme").contentType(MediaType.APPLICATION_JSON).content(connexion(bon)))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/permissions").header("Authorization", token))
            .andExpect(status().isOk()).andExpect(jsonPath("plateforme").value(true));
        mvc.perform(get("/api/plateforme/structures").header("Authorization", token)).andExpect(status().isOk());
        mvc.perform(get("/api/structure").header("Authorization", token)).andExpect(status().isForbidden());
    }

    @Test
    void platformCanSetModuleTariffWithoutInventingDefaultPrices() throws Exception {
        var platform = new PlatformPrincipal("platform@example.test");
        mvc.perform(get("/api/plateforme/structures/tarifs").with(user(platform)))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].montantMensuel").isEmpty());
        mvc.perform(put("/api/plateforme/structures/tarifs/LABORATOIRE").with(user(platform))
            .contentType(MediaType.APPLICATION_JSON).content("{\"montantMensuel\":-1}"))
            .andExpect(status().isBadRequest());
        mvc.perform(put("/api/plateforme/structures/tarifs/LABORATOIRE").with(user(platform))
            .contentType(MediaType.APPLICATION_JSON).content("{\"montantMensuel\":25000}"))
            .andExpect(status().isOk()).andExpect(jsonPath("montantMensuel").value(25000));
    }

    /** Une structure signale un problème ; Keneyaso le voit, répond ; la structure lit la réponse ; une autre ne voit rien. */
    @Test
    void retoursDesStructuresJusquALaReponseDeKeneyaso() throws Exception {
        String a = inscrire("retours-a@example.test", "Clinique A"), b = inscrire("retours-b@example.test", "Clinique B");
        mvc.perform(post("/api/retours").header("Authorization", a).contentType(MediaType.APPLICATION_JSON)
            .content("{\"type\":\"PROBLEME\",\"titre\":\"x\",\"description\":\"court\"}")).andExpect(status().isBadRequest());
        String cree = mvc.perform(post("/api/retours").header("Authorization", a).contentType(MediaType.APPLICATION_JSON).content("""
            {"type":"PROBLEME","module":"Caisse","titre":"Le reçu ne s'imprime pas","description":"Après l'encaissement, le bouton imprimer ne fait rien.",
             "urgence":"HAUTE","page":"/caisse"}
            """)).andExpect(status().isCreated()).andExpect(jsonPath("statut").value("NOUVEAU"))
            .andExpect(jsonPath("structureNom").value("Clinique A")).andReturn().getResponse().getContentAsString();
        long id = json.readTree(cree).get("id").asLong();
        mvc.perform(get("/api/retours").header("Authorization", a)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/retours").header("Authorization", b)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));

        var platform = new PlatformPrincipal("platform@example.test");
        mvc.perform(post("/api/retours").with(user(platform)).contentType(MediaType.APPLICATION_JSON)
            .content("{\"type\":\"AUTRE\",\"titre\":\"Plateforme\",\"description\":\"La plateforme n'écrit pas ici.\"}"))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/plateforme/retours").header("Authorization", a)).andExpect(status().isForbidden());
        mvc.perform(get("/api/plateforme/retours").with(user(platform))).andExpect(status().isOk())
            .andExpect(jsonPath("nouveaux").value(1)).andExpect(jsonPath("retours[0].titre").value("Le reçu ne s'imprime pas"));
        mvc.perform(put("/api/plateforme/retours/" + id).with(user(platform)).contentType(MediaType.APPLICATION_JSON)
            .content("{\"statut\":\"RESOLU\"}")).andExpect(status().isBadRequest());
        mvc.perform(put("/api/plateforme/retours/" + id).with(user(platform)).contentType(MediaType.APPLICATION_JSON)
            .content("{\"statut\":\"RESOLU\",\"reponse\":\"Corrigé : mettez à jour la page (Ctrl+F5).\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("reponseLue").value(false));
        mvc.perform(get("/api/retours").header("Authorization", a)).andExpect(jsonPath("$[0].statut").value("RESOLU"))
            .andExpect(jsonPath("$[0].reponse").value("Corrigé : mettez à jour la page (Ctrl+F5)."));
        mvc.perform(post("/api/retours/" + id + "/lu").header("Authorization", b)).andExpect(status().isNotFound());
        mvc.perform(post("/api/retours/" + id + "/lu").header("Authorization", a)).andExpect(jsonPath("reponseLue").value(true));
    }

    private String inscrire(String email, String nom) throws Exception {
        mvc.perform(post("/api/auth/inscription-structure").contentType(MediaType.APPLICATION_JSON)
            .content("{\"nom\":\"" + nom + "\",\"email\":\"" + email + "\",\"password\":\"password-test-12345\"}")).andExpect(status().isCreated());
        String login = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + email + "\",\"password\":\"password-test-12345\"}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(login).get("token").asText();
    }

    @Test
    void publicRegistrationCannotGrantModulesAndRejectsDuplicateEmail() throws Exception {
        String request = """
            {"nom":"Centre inscrit","email":"inscription@example.test","password":"password-test-12345","modules":["LABORATOIRE"]}
            """;
        mvc.perform(post("/api/auth/inscription-structure").contentType(MediaType.APPLICATION_JSON).content(request))
            .andExpect(status().isCreated());
        mvc.perform(post("/api/auth/inscription-structure").contentType(MediaType.APPLICATION_JSON).content(request))
            .andExpect(status().isConflict());
        String login = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"inscription@example.test\",\"password\":\"password-test-12345\"}"))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String token = "Bearer " + json.readTree(login).get("token").asText();
        mvc.perform(get("/api/laboratoire/demandes").header("Authorization", token)).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/utilisateurs/patients/count").header("Authorization", token)).andExpect(status().isForbidden());
        mvc.perform(get("/api/structure").header("Authorization", token)).andExpect(status().isOk())
            .andExpect(jsonPath("nom").value("Centre inscrit"));
    }

    @Test
    void provisionLoginAndModuleRevocation() throws Exception {
        var platform = new PlatformPrincipal("platform@example.test");
        String created = mvc.perform(post("/api/plateforme/structures").with(user(platform))
            .contentType(MediaType.APPLICATION_JSON).content("""
            {"nom":"Centre indépendant","email":"independant@example.test","password":"password-test-12345","modules":["LABORATOIRE"]}
            """)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        long id = json.readTree(created).get("id").asLong();
        String login = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
            {"email":"independant@example.test","password":"password-test-12345"}
            """)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String token = "Bearer " + json.readTree(login).get("token").asText();
        mvc.perform(get("/api/structure").header("Authorization", token)).andExpect(status().isOk())
            .andExpect(jsonPath("nom").value("Centre indépendant"));
        mvc.perform(get("/api/plateforme/structures").header("Authorization", token)).andExpect(status().isForbidden());
        mvc.perform(get("/api/caisse/tickets").header("Authorization", token)).andExpect(status().isForbidden());
        mvc.perform(get("/api/laboratoire/demandes").header("Authorization", token)).andExpect(status().isOk());
        mvc.perform(put("/api/plateforme/structures/" + id + "/abonnement").with(user(platform))
            .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0,\"active\":true,\"modules\":[]}"))
            .andExpect(status().isOk());
        mvc.perform(get("/api/laboratoire/demandes").header("Authorization", token)).andExpect(status().isForbidden());
    }

    /** Tableau de bord plateforme : recherche, filtres d'état et chiffres calculés par la base, sur un grand nombre d'établissements. */
    @Test
    void tableauDeBordPlateformePagineEtFiltreBeaucoupDEtablissements() throws Exception {
        var platform = new PlatformPrincipal("platform@example.test");
        java.time.LocalDate aujourdhui = java.time.LocalDate.now(java.time.ZoneOffset.UTC);
        java.util.List<Gestion.Clinique.Samake.Model.Structure> lot = new java.util.ArrayList<>();
        for (int i = 0; i < 600; i++) {
            var s = new Gestion.Clinique.Samake.Model.Structure();
            s.setNom("Centre Lot " + i);
            s.setTelephone("7600" + String.format("%04d", i));
            // 400 actives, 100 qui expirent dans 10 jours, 60 expirées, 40 suspendues
            if (i < 400) s.setModules(new java.util.HashSet<>(java.util.Set.of(Gestion.Clinique.Samake.Model.ModuleStructure.ACCUEIL)));
            else if (i < 500) { s.setModules(new java.util.HashSet<>(java.util.Set.of(Gestion.Clinique.Samake.Model.ModuleStructure.LABORATOIRE))); s.setAbonnementJusquau(aujourdhui.plusDays(10)); }
            else if (i < 560) { s.setModules(new java.util.HashSet<>(java.util.Set.of(Gestion.Clinique.Samake.Model.ModuleStructure.ACCUEIL))); s.setAbonnementJusquau(aujourdhui.minusDays(3)); }
            else { s.setActive(false); }
            lot.add(s);
        }
        structuresRepo.saveAll(lot);

        var page = json.readTree(mvc.perform(get("/api/plateforme/structures/page").param("q", "centre lot").param("taille", "25").with(user(platform)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        org.junit.jupiter.api.Assertions.assertEquals(600, page.get("total").asLong());
        org.junit.jupiter.api.Assertions.assertEquals(25, page.get("contenu").size());
        mvc.perform(get("/api/plateforme/structures/page").param("q", "centre lot").param("etat", "EXPIRE_BIENTOT").param("tri", "echeance").with(user(platform)))
            .andExpect(status().isOk()).andExpect(jsonPath("total").value(100));
        mvc.perform(get("/api/plateforme/structures/page").param("q", "centre lot").param("etat", "EXPIREE").with(user(platform)))
            .andExpect(status().isOk()).andExpect(jsonPath("total").value(60));
        mvc.perform(get("/api/plateforme/structures/page").param("q", "centre lot").param("etat", "SUSPENDUE").with(user(platform)))
            .andExpect(status().isOk()).andExpect(jsonPath("total").value(40));
        mvc.perform(get("/api/plateforme/structures/page").param("q", "centre lot").param("module", "LABORATOIRE").with(user(platform)))
            .andExpect(status().isOk()).andExpect(jsonPath("total").value(100));
        mvc.perform(get("/api/plateforme/structures/page").param("q", "76000042").with(user(platform)))
            .andExpect(status().isOk()).andExpect(jsonPath("total").value(1)).andExpect(jsonPath("contenu[0].nom").value("Centre Lot 42"));
        mvc.perform(get("/api/plateforme/structures/page").param("etat", "INCONNU").with(user(platform))).andExpect(status().isBadRequest());

        var chiffres = json.readTree(mvc.perform(get("/api/plateforme/structures/indicateurs").with(user(platform)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        org.junit.jupiter.api.Assertions.assertTrue(chiffres.get("total").asLong() >= 600);
        org.junit.jupiter.api.Assertions.assertTrue(chiffres.get("expirentBientot").asLong() >= 100);
        org.junit.jupiter.api.Assertions.assertTrue(chiffres.get("suspendues").asLong() >= 40);
        org.junit.jupiter.api.Assertions.assertEquals(chiffres.get("total").asLong(), chiffres.get("actives").asLong()
            + chiffres.get("expirees").asLong() + chiffres.get("suspendues").asLong() + chiffres.get("sansModule").asLong());
        // Un établissement ne lit jamais ces chiffres.
        String clinique = inscrire("tableau-plateforme@example.test", "Clinique Tableau");
        mvc.perform(get("/api/plateforme/structures/indicateurs").header("Authorization", clinique)).andExpect(status().isForbidden());
        mvc.perform(get("/api/plateforme/structures/page").header("Authorization", clinique)).andExpect(status().isForbidden());
    }
}
