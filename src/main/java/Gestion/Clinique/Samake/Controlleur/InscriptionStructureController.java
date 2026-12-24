package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.config.Acces;
import Gestion.Clinique.Samake.Service.StructureProvisioning;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import java.util.Set;

@Acces(Acces.Perimetre.PUBLIC)
@RestController
@RequestMapping("/api/auth/inscription-structure")
@RequiredArgsConstructor
public class InscriptionStructureController {
    private final StructureProvisioning provisioning;
    private final Gestion.Clinique.Samake.SecurityConfig.ConnexionLimiteur limiteur;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Confirmation inscrire(@RequestBody Demande demande, jakarta.servlet.http.HttpServletRequest requete) {
        // Page ouverte à tous : sans limite, un robot remplirait la plateforme de fausses structures (8 par poste et par 5 minutes).
        limiteur.verifier("inscription", requete.getRemoteAddr(), requete.getRemoteAddr());
        provisioning.creer(new PlateformeController.Creation(demande.nom(), demande.email(), demande.password(), Set.of(), null),
            new StructureProvisioning.Coordonnees(demande.typeStructure(), demande.telephone(), demande.adresse()));
        return new Confirmation("Votre espace est créé. Connectez-vous pour configurer votre structure. Les modules seront activés après validation de votre abonnement.");
    }
    /** {@code typeStructure}, {@code telephone} et {@code adresse} sont facultatifs. */
    public record Demande(String nom, String email, String password, String typeStructure, String telephone, String adresse) {}
    public record Confirmation(String message) {}
}
