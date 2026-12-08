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

    @DynamicPropertySource
    static void platformCredentials(DynamicPropertyRegistry properties) {
        properties.add("keneyaso.platform.email", () -> "platform@example.test");
        properties.add("keneyaso.platform.password-hash", () -> BCrypt.hashpw("test-platform-password", BCrypt.gensalt(4)));
    }

    @Test
    void platformLoginOpensSubscriptionAreaWithoutOpeningClinicalData() throws Exception {
        String response = mvc.perform(post("/api/auth/plateforme").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"platform@example.test\",\"password\":\"test-platform-password\"}"))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String token = "Bearer " + json.readTree(response).get("token").asText();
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
}
