package Gestion.Clinique.Samake.Auth;

import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.SecurityConfig.ConnexionLimiteur;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
public class MotDePasseOublieController {
    /** Même réponse que le compte existe ou non : on ne révèle pas qui est inscrit. */
    static final String REPONSE = "Si ce compte existe, la direction de l’établissement a été prévenue. Présentez-vous avec une pièce "
        + "d’identité pour recevoir un mot de passe provisoire. Si une adresse e-mail est enregistrée, un lien valable 30 minutes "
        + "vient aussi d’y être envoyé.";
    private final MotDePasseOublieService service;
    private final ConnexionLimiteur limiteur;

    public MotDePasseOublieController(MotDePasseOublieService service, ConnexionLimiteur limiteur) {
        this.service = service;
        this.limiteur = limiteur;
    }

    public record DemandeOubli(String identifiant) {}
    public record Reinitialisation(String jeton, String nouveauMotDePasse) {}
    public record Verification(boolean identiteVerifiee) {}

    @Gestion.Clinique.Samake.config.Acces(Gestion.Clinique.Samake.config.Acces.Perimetre.PUBLIC)
    @PostMapping("/api/auth/mot-de-passe-oublie")
    public Map<String, String> oubli(@RequestBody DemandeOubli demande, HttpServletRequest requete) {
        // Chaque demande compte (pas de « réussite ») : 8 par compte et par poste toutes les 5 minutes, au plus.
        limiteur.verifier("oubli", requete.getRemoteAddr(), demande == null ? null : demande.identifiant());
        if (demande != null) service.demander(demande.identifiant());
        return Map.of("message", REPONSE);
    }

    @Gestion.Clinique.Samake.config.Acces(Gestion.Clinique.Samake.config.Acces.Perimetre.PUBLIC)
    @PostMapping("/api/auth/reinitialiser-mot-de-passe")
    public Map<String, String> reinitialiser(@RequestBody Reinitialisation demande, HttpServletRequest requete) {
        limiteur.verifier("reinitialisation", requete.getRemoteAddr(), "lien");
        service.reinitialiser(demande == null ? null : demande.jeton(), demande == null ? null : demande.nouveauMotDePasse());
        return Map.of("message", "Mot de passe changé. Connectez-vous avec le nouveau.");
    }

    @Gestion.Clinique.Samake.config.Acces(Gestion.Clinique.Samake.config.Acces.Perimetre.STRUCTURE)
    @GetMapping("/api/admin/mots-de-passe/demandes")
    public List<MotDePasseOublieService.Demande> demandes() { return service.enAttente(); }

    @Gestion.Clinique.Samake.config.Acces(Gestion.Clinique.Samake.config.Acces.Perimetre.STRUCTURE)
    @PostMapping("/api/admin/utilisateurs/{id}/mot-de-passe-provisoire")
    @ResponseStatus(HttpStatus.OK)
    public MotDePasseOublieService.Provisoire provisoire(@PathVariable Long id, @RequestBody Verification verification,
                                                         @AuthenticationPrincipal Utilisateur moi) {
        return service.provisoire(id, moi, verification != null && verification.identiteVerifiee());
    }
}
