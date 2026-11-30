package Gestion.Clinique.Samake;

import Gestion.Clinique.Samake.Model.Departement;
import Gestion.Clinique.Samake.Repository.DepartementRepository;
import Gestion.Clinique.Samake.Repository.RoleRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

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
class SamakeApplicationTests {

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private RoleRepository roles;
    @Autowired private DepartementRepository departements;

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
        String staff = login("accueil@example.test", "test-staff-password");
        String edit = "/api/admin/utilisateurs/modifier/" + staffId;

        mvc.perform(get("/api/receptionniste/ticket/afficherTous")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/receptionniste/ticket/afficherTous").header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isOk());
        mvc.perform(post("/api/receptionniste/ticket/Creer").header(HttpHeaders.AUTHORIZATION, staff)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/receptionniste/ticket/payer/1").header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/medecin/patients/afficherTous").header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/permissions").header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isForbidden());
        mvc.perform(account(HttpMethod.PUT, edit, admin, departementId, roleId).param("permissions", "[\"ROLE_ADMIN\"]"))
                .andExpect(status().isBadRequest());
        mvc.perform(account(HttpMethod.PUT, edit, admin, departementId, roleId).param("permissions", "[]"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.permissions").isEmpty());
        mvc.perform(get("/api/auth/permissions").header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isOk()).andExpect(jsonPath("$.permissions").isEmpty());
        mvc.perform(get("/api/receptionniste/ticket/afficherTous").header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isForbidden());
    }

    private String login(String email, String password) throws Exception {
        String response = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.token").isString())
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(response).get("token").asText();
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
