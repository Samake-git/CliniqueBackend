package Gestion.Clinique.Samake;

import Gestion.Clinique.Samake.Repository.RoleRepository;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.bcrypt.BCrypt;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Le lien reçu par e-mail : usage unique, et l'ancien mot de passe comme les anciennes sessions cessent de valoir. */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:oubli;MODE=MySQL", "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop", "keneyaso.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
    "keneyaso.admin.email=", "keneyaso.admin.password=",
    "keneyaso.mail.enabled=true", "keneyaso.application.url=https://clinique.example.test"
})
@AutoConfigureMockMvc
@org.springframework.test.context.TestExecutionListeners({org.springframework.test.context.support.DependencyInjectionTestExecutionListener.class,
    org.springframework.test.context.bean.override.BeanOverrideTestExecutionListener.class,
    org.springframework.test.context.bean.override.mockito.MockitoResetTestExecutionListener.class})
class MotDePasseParLienTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired RoleRepository roles;
    @MockitoBean JavaMailSender courrier;

    @DynamicPropertySource
    static void plateforme(DynamicPropertyRegistry p) {
        p.add("keneyaso.platform.email", () -> "plateforme-oubli@example.test");
        p.add("keneyaso.platform.password-hash", () -> BCrypt.hashpw("mot-de-passe-plateforme", BCrypt.gensalt(4)));
        p.add("keneyaso.platform.totp-secret", () -> PlatformWorkflowTest.SECRET);
    }

    @Test
    void leLienNeSertQuUneFoisEtFermeLesAnciennesSessions() throws Exception {
        String plateforme = "Bearer " + json.readTree(mvc.perform(post("/api/auth/plateforme").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", "plateforme-oubli@example.test", "password", "mot-de-passe-plateforme",
                    "codeVerification", PlatformWorkflowTest.code(0)))))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("token").asText();
        mvc.perform(post("/api/plateforme/structures").header("Authorization", plateforme).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("nom", "Clinique Lien", "email", "direction@lien.test", "password", "password-test-12345",
                    "modules", java.util.EnumSet.allOf(Gestion.Clinique.Samake.Model.ModuleStructure.class),
                    "jusquau", java.time.LocalDate.now().plusMonths(1).toString()))))
            .andExpect(status().is2xxSuccessful());
        String ancienne = connexion("direction@lien.test", "password-test-12345");

        mvc.perform(post("/api/auth/mot-de-passe-oublie").contentType(MediaType.APPLICATION_JSON)
            .content("{\"identifiant\":\"direction@lien.test\"}")).andExpect(status().isOk());
        ArgumentCaptor<SimpleMailMessage> message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(courrier, atLeastOnce()).send(message.capture());
        String texte = message.getValue().getText();
        Matcher m = Pattern.compile("https://clinique\\.example\\.test/reinitialiser-mot-de-passe#jeton=([A-Za-z0-9_-]+)").matcher(texte);
        assertTrue(m.find(), texte);
        String jeton = m.group(1);

        String corps = json.writeValueAsString(Map.of("jeton", jeton, "nouveauMotDePasse", "nouveau-mot-de-passe-2026"));
        mvc.perform(post("/api/auth/reinitialiser-mot-de-passe").contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("jeton", jeton, "nouveauMotDePasse", "court")))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/reinitialiser-mot-de-passe").contentType(MediaType.APPLICATION_JSON).content(corps)).andExpect(status().isOk());
        mvc.perform(post("/api/auth/reinitialiser-mot-de-passe").contentType(MediaType.APPLICATION_JSON).content(corps)).andExpect(status().isBadRequest());

        mvc.perform(get("/api/auth/permissions").header("Authorization", ancienne)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"direction@lien.test\",\"password\":\"password-test-12345\"}")).andExpect(status().isUnauthorized());
        connexion("direction@lien.test", "nouveau-mot-de-passe-2026");
    }

    private String connexion(String email, String motDePasse) throws Exception {
        String r = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", motDePasse))))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(r).get("token").asText();
    }
}
