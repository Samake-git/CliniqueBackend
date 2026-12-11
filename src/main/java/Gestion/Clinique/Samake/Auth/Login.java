package Gestion.Clinique.Samake.Auth;

import Gestion.Clinique.Samake.config.Acces;

import Gestion.Clinique.Samake.DTO.ReqRep;
import Gestion.Clinique.Samake.Model.RoleType;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.SecurityConfig.JwtUtile;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.List;

@Acces(Acces.Perimetre.PUBLIC)
@RestController
@RequestMapping("/api/auth")
@lombok.RequiredArgsConstructor
public class Login {

    private final AuthenticationManager authenticationManager;

    private final JwtUtile jwtUtile;
    private final Gestion.Clinique.Samake.Service.StructureAccess structures;
    private final Gestion.Clinique.Samake.SecurityConfig.PlatformIdentity platformIdentity;

    @PostMapping("/plateforme")
    public ReqRep plateforme(@RequestBody ReqRep demande) {
        var principal = platformIdentity.authenticate(demande.getEmail(), demande.getPassword());
        if (principal == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Identifiants incorrects.");
        ReqRep response = new ReqRep();
        response.setToken(jwtUtile.generateToken(principal));
        response.setRoleType(principal.getRoleType());
        response.setPermissions(List.of());
        return response;
    }

    @PostMapping("/login")
    public ReqRep login(@RequestBody ReqRep loginRequest) {
        ReqRep response = new ReqRep();
        try {
            var authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(loginRequest.getEmail(), loginRequest.getPassword())
            );

            Utilisateur user = (Utilisateur) authentication.getPrincipal();

            String jwt = jwtUtile.generateToken(user);
            String refreshToken = jwtUtile.generateRefreshToken(new HashMap<>(), user);

            // Ajouter les détails de l'utilisateur dans la réponse
            response.setStatusCode(200);
            response.setToken(jwt);
            response.setRoleType(user.getRoleType());
            response.setPermissions(structures.permissions(user));
            var structure = structures.current();
            response.setModules(structure.getModules().stream().filter(structure::moduleActif).map(Enum::name).sorted().toList());
            response.setRefreshToken(refreshToken);
            response.setExpirationTime("24Hrs");
            response.setNom(user.getNom());
            response.setPrenom(user.getPrenom());
            response.setEmail(user.getEmail());
            response.setPhone(user.getPhone());
            response.setAdresse(user.getAdresse());
            response.setId(user.getId());
            response.setPhotos(user.getPhotos());
            response.setMessage("Successfully Logged In");
            response.setChangementMotDePasse(user.doitChangerMotDePasse());


        } catch (AuthenticationException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Identifiants incorrects.");
        }
        return response;
    }

    @GetMapping("/permissions")
    public PermissionsSession permissions(@AuthenticationPrincipal Utilisateur utilisateur) {
        if (utilisateur instanceof Gestion.Clinique.Samake.SecurityConfig.PlatformPrincipal) {
            return new PermissionsSession(List.of(), utilisateur.getRoleType(), true);
        }
        return new PermissionsSession(structures.permissions(utilisateur), utilisateur.getRoleType(),
            false);
    }

    public record PermissionsSession(List<String> permissions, RoleType roleType, boolean plateforme) {
    }
}
