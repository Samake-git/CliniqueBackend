package Gestion.Clinique.Samake;

import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.StructureRepository;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import tools.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:structures;MODE=MySQL",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "keneyaso.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
    "keneyaso.admin.email=", "keneyaso.admin.password="
})
@AutoConfigureMockMvc
@Transactional
@org.springframework.test.context.TestExecutionListeners({
    org.springframework.test.context.support.DependencyInjectionTestExecutionListener.class,
    org.springframework.test.context.transaction.TransactionalTestExecutionListener.class
})
class StructureAccessTest {
    @Autowired MockMvc mvc;
    @Autowired StructureRepository structures;
    @Autowired UtilisateurRepository utilisateurs;
    @Autowired ObjectMapper json;

    @Test
    void officialLogoIsValidatedAndServedOnlyToAuthenticatedStructure() throws Exception {
        Utilisateur compte = new Utilisateur();
        compte.setEmail("logo@example.test");
        compte.setStructure(structures.findById(1L).orElseThrow());
        utilisateurs.save(compte);
        var admin = UsernamePasswordAuthenticationToken.authenticated(compte, null,
            java.util.List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        mvc.perform(multipart("/api/structure/logo").file(new MockMultipartFile("fichier", "x.png", "image/png", "wrong".getBytes()))
            .with(authentication(admin))).andExpect(status().isBadRequest());
        byte[] image = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/lX8AAAAASUVORK5CYII=");
        String stored = null;
        try {
            String body = mvc.perform(multipart("/api/structure/logo")
                .file(new MockMultipartFile("fichier", "logo.png", "image/png", image))
                .with(authentication(admin))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            stored = json.readTree(body).get("logo").asText();
            mvc.perform(get("/api/structure/logo").with(authentication(admin)))
                .andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_PNG));
            mvc.perform(get("/api/structure/logo")).andExpect(status().isUnauthorized());
        } finally {
            if (stored != null) Files.deleteIfExists(Path.of("images_du_projet", stored));
        }
    }

    @Test
    void settingsAlwaysBelongToAuthenticatedAccount() throws Exception {
        Structure premiere = structures.findById(1L).orElseThrow();
        premiere.setNom("Centre A");
        structures.save(premiere);
        Structure seconde = new Structure();
        seconde.setNom("Centre B");
        structures.save(seconde);
        Utilisateur compte = new Utilisateur();
        compte.setEmail("structure-a@example.test");
        compte.setStructure(premiere);
        utilisateurs.save(compte);
        mvc.perform(get("/api/structure").param("structure_id", seconde.getId().toString()).with(user(compte)))
            .andExpect(status().isOk()).andExpect(jsonPath("nom").value("Centre A"));
        String modification = """
            {"version":0,"nom":"Centre A modifié","devise":"XOF","fuseauHoraire":"Africa/Bamako",
             "agrement":"0123/MS","nif":"NIF-TEST-1","rccm":"RCCM-TEST-1","compteBancaire":"Banque Test 001","responsable":"Dr Test, directeur"}
            """;
        mvc.perform(put("/api/structure").with(user(compte)).contentType(MediaType.APPLICATION_JSON)
            .content(modification)).andExpect(status().isForbidden());
        var admin = UsernamePasswordAuthenticationToken.authenticated(compte, null,
            java.util.List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        mvc.perform(put("/api/structure").with(authentication(admin))
            .contentType(MediaType.APPLICATION_JSON).content(modification))
            .andExpect(status().isOk()).andExpect(jsonPath("nom").value("Centre A modifié"))
            .andExpect(jsonPath("nif").value("NIF-TEST-1")).andExpect(jsonPath("rccm").value("RCCM-TEST-1"))
            .andExpect(jsonPath("compteBancaire").value("Banque Test 001")).andExpect(jsonPath("responsable").value("Dr Test, directeur"))
            .andExpect(jsonPath("mentionsLegales").doesNotExist());
        org.assertj.core.api.Assertions.assertThat(structures.findById(1L).orElseThrow().mentionsLegales())
            .isEqualTo("Agrément 0123/MS · NIF NIF-TEST-1 · RCCM RCCM-TEST-1");
        mvc.perform(put("/api/structure").with(authentication(admin)).contentType(MediaType.APPLICATION_JSON)
            .content("{\"version\":1,\"nom\":\"Centre A\",\"devise\":\"XOF\",\"fuseauHoraire\":\"Africa/Bamako\",\"nif\":\"" + "9".repeat(61) + "\"}"))
            .andExpect(status().isBadRequest());
        mvc.perform(put("/api/structure").with(authentication(admin))
            .contentType(MediaType.APPLICATION_JSON).content(modification)).andExpect(status().isConflict());
    }

    @Test
    void unmappedAccountCannotUseAnotherStructure() throws Exception {
        Utilisateur compte = new Utilisateur();
        compte.setEmail("sans-structure@example.test");
        utilisateurs.save(compte);
        mvc.perform(get("/api/structure").with(user(compte))).andExpect(status().isOk());
        mvc.perform(get("/api/structure")).andExpect(status().isUnauthorized());
    }
}
