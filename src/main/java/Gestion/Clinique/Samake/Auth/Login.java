package Gestion.Clinique.Samake.Auth;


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

@RestController
@RequestMapping("/api/auth")
@AllArgsConstructor
public class Login {

    private AuthenticationManager authenticationManager;

    private JwtUtile jwtUtile;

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
            response.setPermissions(user.permissionsEffectives());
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


        } catch (AuthenticationException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Identifiants incorrects.");
        }
        return response;
    }

    @GetMapping("/permissions")
    public PermissionsSession permissions(@AuthenticationPrincipal Utilisateur utilisateur) {
        return new PermissionsSession(utilisateur.permissionsEffectives(), utilisateur.getRoleType());
    }

    public record PermissionsSession(List<String> permissions, RoleType roleType) {
    }
}
