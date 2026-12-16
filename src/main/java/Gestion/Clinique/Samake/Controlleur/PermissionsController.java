package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.config.Acces;
import Gestion.Clinique.Samake.SecurityConfig.Permission;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

@Acces(Acces.Perimetre.ABONNEMENT_ACTIF)
@RestController
@RequestMapping("/api/admin/permissions")
public class PermissionsController {
    private final UtilisateurRepository utilisateurs;

    public PermissionsController(UtilisateurRepository utilisateurs) {
        this.utilisateurs = utilisateurs;
    }

    @GetMapping
    public List<String> catalogue() {
        return Arrays.stream(Permission.values()).map(Permission::code).toList();
    }

    /** Droits par défaut d'un rôle : servent de point de départ quand l'administrateur choisit les droits à la main. */
    @GetMapping("/roles/{role}")
    public List<String> parDefaut(@PathVariable String role) {
        return Permission.defaultsForRole(role).stream().filter(p -> !Permission.interditPourRole(p, role))
                .map(Permission::code).sorted().toList();
    }

    @PutMapping("/comptes/{id}")
    @Transactional
    public DroitsCompte modifier(@PathVariable long id, @RequestBody Modification modification) {
        var compte = utilisateurs.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        String role = compte.getRoleType() == null ? "" : compte.getRoleType().getNom();
        if (role.isEmpty() || "ADMIN".equals(role) || "PATIENT".equals(role)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Les droits de ce compte sont définis par son rôle.");
        }
        Set<String> droits = modification.permissions();
        if (droits != null && droits.stream().anyMatch(code -> code == null || Permission.fromCode(code).isEmpty())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Permission inconnue.");
        }
        if (droits != null && droits.stream().map(Permission::fromCode)
                .anyMatch(p -> p.isPresent() && Permission.interditPourRole(p.get(), role))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "RECEPTIONNISTE".equals(role)
                    ? "Un réceptionniste ne peut pas annuler un encaissement."
                    : "Ce rôle n’encaisse ni ne décaisse : tous les paiements passent par la caisse.");
        }
        compte.appliquerPermissions(droits);
        return new DroitsCompte(compte.permissionsEffectives(), compte.hasPermissionsPersonnalisees());
    }

    public record Modification(@JsonProperty(required = true) Set<String> permissions) {}
    public record DroitsCompte(List<String> permissions, boolean permissionsPersonnalisees) {}
}
