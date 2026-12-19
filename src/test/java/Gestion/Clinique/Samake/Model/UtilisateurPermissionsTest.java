package Gestion.Clinique.Samake.Model;

import Gestion.Clinique.Samake.DTO.UtilisateurAdminDTO;
import Gestion.Clinique.Samake.SecurityConfig.Permission;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class UtilisateurPermissionsTest {

    @Test
    void unePolitiqueVideNeRecuperePasLesDroitsDuRole() {
        Utilisateur utilisateur = avecRole("MEDECIN");
        assertThat(utilisateur.permissionsEffectives()).isNotEmpty();

        utilisateur.appliquerPermissions(Set.of());
        assertThat(utilisateur.permissionsEffectives()).isEmpty();
        assertThat(utilisateur.hasPermissionsPersonnalisees()).isTrue();
        assertThat(utilisateur.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_MEDECIN");

        utilisateur.appliquerPermissions(null);
        assertThat(utilisateur.hasPermissionsPersonnalisees()).isFalse();
        assertThat(utilisateur.permissionsEffectives())
                .containsExactlyInAnyOrderElementsOf(Permission.defaultsForRole("MEDECIN")
                        .stream().map(Permission::code).toList());
    }

    @Test
    void lesDroitsPersonnalisesRemplacentLesDroitsDuRole() {
        Utilisateur utilisateur = avecRole("RECEPTIONNISTE");
        utilisateur.appliquerPermissions(Set.of("LABORATOIRE.READ"));

        assertThat(utilisateur.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder("ROLE_RECEPTIONNISTE", "LABORATOIRE.READ");
    }

    @Test
    void lesRolesReservesConserventLeurPolitique() {
        Utilisateur administrateur = avecRole("ADMIN");
        administrateur.appliquerPermissions(Set.of());
        assertThat(administrateur.permissionsEffectives()).hasSize(Permission.values().length);
        assertThat(administrateur.hasPermissionsPersonnalisees()).isFalse();

        Utilisateur patient = avecRole("PATIENT");
        patient.appliquerPermissions(Set.of("LABORATOIRE.READ"));
        assertThat(patient.permissionsEffectives()).isEmpty();
        assertThat(patient.hasPermissionsPersonnalisees()).isFalse();
    }

    @Test
    void laReponseAdminInclutLesDroitsSansLeMotDePasse() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        Utilisateur utilisateur = mapper.readValue("{\"nom\":\"Exemple\",\"password\":\"entree\"}", Utilisateur.class);
        utilisateur.setId(42L);
        utilisateur.setRoleType(new RoleType("MEDECIN"));
        utilisateur.appliquerPermissions(Set.of("LABORATOIRE.READ"));

        JsonNode reponse = mapper.valueToTree(new UtilisateurAdminDTO(utilisateur));
        assertThat(utilisateur.getPassword()).isEqualTo("entree");
        assertThat(reponse.path("id").asLong()).isEqualTo(42L);
        assertThat(reponse.path("nom").asText()).isEqualTo("Exemple");
        assertThat(reponse.path("permissions").path(0).asText()).isEqualTo("LABORATOIRE.READ");
        assertThat(reponse.path("permissionsPersonnalisees").asBoolean()).isTrue();
        assertThat(reponse.has("password")).isFalse();
        assertThat(reponse.has("droitsEnregistres")).isFalse();
    }

    @Test
    void lesRolesDAccueilEtDeSoinsPeuventFaireLeurTravail() {
        assertThat(Permission.defaultsForRole("RECEPTIONNISTE")).contains(Permission.PATIENTS_CREATE, Permission.PATIENTS_UPDATE);
        assertThat(Permission.defaultsForRole("MEDECIN")).contains(Permission.TRIAGE_CREATE, Permission.TRIAGE_UPDATE);
        assertThat(avecRole("MEDECIN").permissionsEffectives()).contains("CONSULTATIONS.CREATE", "TRIAGE.CREATE");
    }

    private Utilisateur avecRole(String nom) {
        Utilisateur utilisateur = new Utilisateur();
        utilisateur.setRoleType(new RoleType(nom));
        return utilisateur;
    }
}
