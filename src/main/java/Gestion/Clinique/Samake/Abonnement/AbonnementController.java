package Gestion.Clinique.Samake.Abonnement;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.SecurityConfig.PlatformPrincipal;
import Gestion.Clinique.Samake.SecurityConfig.StructureContext;
import Gestion.Clinique.Samake.config.Acces;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Set;

/**
 * « Mon abonnement » : l'administrateur d'une structure consulte son offre, ajoute ou résilie des modules,
 * renouvelle, règle ses factures et retrouve ses reçus. Accessible même abonnement expiré
 * ({@link Acces.Perimetre#STRUCTURE}) : c'est ici que l'on renouvelle.
 */
@Acces(Acces.Perimetre.STRUCTURE)
@RestController
@RequestMapping("/api/abonnement")
@RequiredArgsConstructor
public class AbonnementController {
    private final AbonnementService abonnements;
    private final PaiementAbonnementService paiements;
    private final PasserelleMobileMoneyConfiguree passerelle;
    private final PaiementAbonnementRepository depotPaiements;
    private final ConsommationService consommations;

    /** Bandeau d'échéance pour tout le personnel de la structure. */
    @GetMapping("/etat")
    public Vues.Etat etat(@AuthenticationPrincipal Utilisateur principal) {
        return abonnements.etatPourLePersonnel(structure(principal));
    }

    @GetMapping
    public Vues.Abonnement consulter(@AuthenticationPrincipal Utilisateur principal) {
        return abonnements.vue(structure(principal));
    }

    /** Relevé de consommation du mois (format AAAA-MM, mois en cours par défaut). */
    @GetMapping("/consommation")
    public Vues.Consommation consommation(@AuthenticationPrincipal Utilisateur principal,
                                          @RequestParam(required = false) String mois) {
        return consommations.releve(structure(principal), mois(mois));
    }

    static YearMonth mois(String valeur) {
        if (valeur == null || valeur.isBlank()) return YearMonth.now(ReglesAbonnement.BAMAKO);
        try {
            return YearMonth.parse(valeur.trim());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mois attendu au format AAAA-MM.");
        }
    }

    @PostMapping("/modules/{module}/activation")
    @ResponseStatus(HttpStatus.CREATED)
    public Vues.FactureResume activer(@AuthenticationPrincipal Utilisateur principal, @PathVariable ModuleStructure module) {
        return abonnements.demanderActivation(structure(principal), module, principal.getEmail());
    }

    @PostMapping("/modules/{module}/resiliation")
    @ResponseStatus(HttpStatus.CREATED)
    public Vues.Demande resilier(@AuthenticationPrincipal Utilisateur principal, @PathVariable ModuleStructure module) {
        return abonnements.demanderResiliation(structure(principal), module, principal.getEmail());
    }

    @PostMapping("/demandes/{id}/annulation")
    public Vues.Abonnement annulerDemande(@AuthenticationPrincipal Utilisateur principal, @PathVariable long id) {
        long structure = structure(principal);
        abonnements.annulerDemande(structure, id);
        return abonnements.vue(structure);
    }

    @PostMapping("/renouvellement")
    @ResponseStatus(HttpStatus.CREATED)
    public Vues.FactureResume renouveler(@AuthenticationPrincipal Utilisateur principal, @RequestBody Renouvellement demande) {
        if (demande == null || demande.mois() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Durée requise.");
        return abonnements.preparerRenouvellement(structure(principal), demande.mois(), demande.modules(), principal.getEmail());
    }

    @GetMapping("/factures")
    public List<Vues.FactureResume> factures(@AuthenticationPrincipal Utilisateur principal) {
        return abonnements.historique(structure(principal));
    }

    @GetMapping("/factures/{id}")
    public Vues.FactureDetail facture(@AuthenticationPrincipal Utilisateur principal, @PathVariable long id) {
        return abonnements.facture(structure(principal), id);
    }

    @PostMapping("/factures/{id}/paiements")
    @ResponseStatus(HttpStatus.CREATED)
    public Vues.Paiement payer(@AuthenticationPrincipal Utilisateur principal, @PathVariable long id,
                               @RequestBody PaiementMobile demande) {
        if (demande == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return paiements.initierMobileMoney(structure(principal), id, demande.operateur(), demande.telephone(), principal.getEmail());
    }

    @GetMapping("/paiements/{id}")
    public Vues.Paiement paiement(@AuthenticationPrincipal Utilisateur principal, @PathVariable long id) {
        return paiements.suivre(structure(principal), id);
    }

    @PostMapping("/paiements/{id}/abandon")
    public Vues.Paiement abandonner(@AuthenticationPrincipal Utilisateur principal, @PathVariable long id) {
        return paiements.abandonner(structure(principal), id);
    }

    /** Démonstration uniquement : simule la réponse du payeur sur son téléphone. Refusé hors mode simulation. */
    @PostMapping("/paiements/{id}/simulation")
    public Vues.Paiement simuler(@AuthenticationPrincipal Utilisateur principal, @PathVariable long id,
                                 @RequestBody Simulation demande) {
        if (passerelle.mode() != PasserelleMobileMoney.Mode.SIMULATION) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        long structure = structure(principal);
        PaiementAbonnement paiement = depotPaiements.findByIdAndStructureId(id, structure)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Paiement introuvable."));
        passerelle.simulerDecision(paiement.getReferenceInterne(), demande != null && demande.accepte());
        return paiements.suivre(structure, id);
    }

    @GetMapping("/paiements/{id}/recu")
    public Vues.Recu recu(@AuthenticationPrincipal Utilisateur principal, @PathVariable long id) {
        long structure = structure(principal);
        PaiementAbonnement paiement = depotPaiements.findByIdAndStructureId(id, structure)
            .filter(p -> p.getStatut() == PaiementAbonnement.Statut.REUSSI)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Reçu introuvable."));
        return new Vues.Recu(AbonnementService.vuePaiement(paiement), abonnements.facture(structure, paiement.getFacture().getId()));
    }

    private static long structure(Utilisateur principal) {
        if (principal == null || principal instanceof PlatformPrincipal) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return StructureContext.id();
    }

    public record Renouvellement(Integer mois, Set<ModuleStructure> modules) {}
    public record PaiementMobile(PaiementAbonnement.Moyen operateur, String telephone) {}
    public record Simulation(boolean accepte) {}
}
