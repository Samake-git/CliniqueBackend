package Gestion.Clinique.Samake.Auth;

import Gestion.Clinique.Samake.config.Acces;

import Gestion.Clinique.Samake.DTO.ReqRep;
import Gestion.Clinique.Samake.Model.RoleType;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.SecurityConfig.JwtUtile;
import Gestion.Clinique.Samake.SecurityConfig.ConnexionLimiteur;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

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
    private final Gestion.Clinique.Samake.Repository.UtilisateurRepository utilisateurs;
    private final org.springframework.security.crypto.password.PasswordEncoder encodeur;
    private final ConnexionLimiteur limiteur;
    private final Gestion.Clinique.Samake.Journal.JournalService journal;

    public record ChangementMotDePasse(String ancienMotDePasse, String nouveauMotDePasse) {}

    /**
     * Le personnel change son mot de passe, en particulier le mot de passe provisoire remis à la création du compte :
     * tant qu'il ne l'a pas fait, le serveur refuse le reste (voir JwtAuthFilter).
     */
    @PutMapping("/mot-de-passe")
    @org.springframework.transaction.annotation.Transactional
    public java.util.Map<String, String> changerMotDePasse(@RequestBody ChangementMotDePasse demande, @AuthenticationPrincipal Utilisateur moi,
                                                           HttpServletRequest requete) {
        if (moi == null || moi instanceof Gestion.Clinique.Samake.SecurityConfig.PlatformPrincipal) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Connectez-vous d’abord.");
        }
        String ancien = demande.ancienMotDePasse(), nouveau = demande.nouveauMotDePasse();
        limiteur.verifier("mot-de-passe", requete.getRemoteAddr(), moi.getUsername());
        if (ancien == null || ancien.isEmpty() || nouveau == null || nouveau.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Saisissez l’ancien et le nouveau mot de passe.");
        }
        Utilisateur compte = utilisateurs.findById(moi.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Compte introuvable."));
        if (!encodeur.matches(ancien, compte.getPassword())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "L’ancien mot de passe est incorrect.");
        }
        if (nouveau.length() < 12 || nouveau.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choisissez un mot de passe d’au moins 12 caractères (72 octets au maximum).");
        }
        if (nouveau.equals(ancien)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choisissez un mot de passe différent de l’ancien.");
        }
        compte.setPassword(encodeur.encode(nouveau));
        compte.setMotDePasseProvisoire(false);
        utilisateurs.save(compte);
        limiteur.reussite("mot-de-passe", requete.getRemoteAddr(), moi.getUsername());
        // Trace sans contenu : qui a changé son mot de passe, et quand. Les autres sessions sont fermées (jeton lié au mot de passe).
        journal.tracer(Gestion.Clinique.Samake.Journal.JournalService.COMPTE, compte.getId(), "MOT_DE_PASSE",
                "Mot de passe changé par la personne elle-même");
        return java.util.Map.of("message", "Mot de passe changé.", "token", jwtUtile.generateToken(compte));
    }

    /** Le navigateur vérifie ici que le serveur répond de nouveau après une coupure. */
    @GetMapping("/ping")
    public org.springframework.http.ResponseEntity<Void> ping() {
        return org.springframework.http.ResponseEntity.noContent().header("Cache-Control", "no-store").build();
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@RequestHeader("Authorization") String autorisation) {
        if (!autorisation.regionMatches(true, 0, "Bearer ", 0, 7)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Connectez-vous d’abord.");
        }
        jwtUtile.revoquer(autorisation.substring(7));
    }

    @PostMapping("/plateforme")
    public ReqRep plateforme(@RequestBody ReqRep demande, HttpServletRequest requete) {
        limiteur.verifier("plateforme", requete.getRemoteAddr(), demande.getEmail());
        var principal = platformIdentity.authenticate(demande.getEmail(), demande.getPassword(), demande.getCodeVerification());
        if (principal == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Identifiants incorrects.");
        limiteur.reussite("plateforme", requete.getRemoteAddr(), demande.getEmail());
        ReqRep response = new ReqRep();
        response.setToken(jwtUtile.generateToken(principal));
        response.setRoleType(principal.getRoleType());
        response.setPlateforme(true);
        response.setPermissions(List.of());
        return response;
    }

    @PostMapping("/login")
    public ReqRep login(@RequestBody ReqRep loginRequest, HttpServletRequest requete) {
        limiteur.verifier("etablissement", requete.getRemoteAddr(), loginRequest.getEmail());
        ReqRep response = new ReqRep();
        try {
            var authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(loginRequest.getEmail(), loginRequest.getPassword())
            );

            Utilisateur user = (Utilisateur) authentication.getPrincipal();
            limiteur.reussite("etablissement", requete.getRemoteAddr(), loginRequest.getEmail());

            String jwt = jwtUtile.generateToken(user);

            // Ajouter les détails de l'utilisateur dans la réponse
            response.setStatusCode(200);
            response.setToken(jwt);
            response.setRoleType(user.getRoleType());
            response.setPermissions(structures.permissions(user));
            var structure = structures.current();
            response.setModules(structure.getModules().stream().filter(structure::moduleActif).map(Enum::name).sorted().toList());
            response.setExpirationTime(user.doitChangerMotDePasse() ? "15 min" : "2 h");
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

    public record MonCompte(String prenom, String nom, String identifiant, String email, String telephone, String role,
                            String structure, String service, String specialite) {}

    /** « Mon compte » : qui est connecté, dans quelle structure. Jamais le mot de passe. */
    @GetMapping("/moi")
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public MonCompte moi(@AuthenticationPrincipal Utilisateur moi) {
        if (moi == null || moi instanceof Gestion.Clinique.Samake.SecurityConfig.PlatformPrincipal) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Connectez-vous d’abord.");
        }
        Utilisateur u = utilisateurs.findById(moi.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Compte introuvable."));
        String email = u.getEmail() != null && u.getEmail().endsWith(".invalid") ? null : u.getEmail();
        return new MonCompte(u.getPrenom(), u.getNom(), u.getUsername(), email, u.getPhone(),
                u.getRoleType() == null ? null : u.getRoleType().getNom(),
                u.getStructure() != null ? u.getStructure().getNom() : (structures.current() == null ? null : structures.current().getNom()),
                u.getDepartement() == null ? null : u.getDepartement().getNom(), u.getSpecialite());
    }

    @GetMapping("/permissions")
    public PermissionsSession permissions(@AuthenticationPrincipal Utilisateur utilisateur) {
        if (utilisateur instanceof Gestion.Clinique.Samake.SecurityConfig.PlatformPrincipal) {
            return new PermissionsSession(List.of(), utilisateur.getRoleType(), true, false, null);
        }
        return new PermissionsSession(structures.permissions(utilisateur), utilisateur.getRoleType(),
            false, utilisateur.doitChangerMotDePasse(), new Identite(utilisateur));
    }

    public record PermissionsSession(List<String> permissions, RoleType roleType, boolean plateforme, boolean changementMotDePasse,
                                     Identite identite) {
    }

    /** Ce qui signe une ordonnance ou un reçu imprimé pendant une coupure. */
    public record Identite(String nom, String prenom, String specialite, String numeroOrdre, String telephone) {
        Identite(Utilisateur u) { this(u.getNom(), u.getPrenom(), u.getSpecialite(), u.getNumeroOrdre(), u.getPhone()); }
    }
}
