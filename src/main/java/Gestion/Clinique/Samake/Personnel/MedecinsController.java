package Gestion.Clinique.Samake.Personnel;

import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.config.Acces;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/personnel/medecins")
@Acces(Acces.Perimetre.ABONNEMENT_ACTIF)
public class MedecinsController {
    private final MedecinsService medecins;

    public MedecinsController(MedecinsService medecins) { this.medecins = medecins; }

    /** Tout le personnel peut savoir qui consulte ; les comptes patients ont leur propre écran de rendez-vous. */
    @GetMapping
    public List<MedecinsService.Medecin> liste(@RequestParam(defaultValue = "false") boolean sagesFemmes, @AuthenticationPrincipal Utilisateur moi) {
        if (moi == null || moi instanceof Patient || moi.getRoleType() == null || "PATIENT".equals(moi.getRoleType().getNom()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return medecins.liste(sagesFemmes, moi.getId());
    }
}
