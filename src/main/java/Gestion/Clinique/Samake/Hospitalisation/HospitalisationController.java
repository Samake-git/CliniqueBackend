package Gestion.Clinique.Samake.Hospitalisation;

import Gestion.Clinique.Samake.Hospitalisation.HospitalisationService.*;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Service.FacturationService;
import Gestion.Clinique.Samake.config.ModuleRequis;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@ModuleRequis(ModuleStructure.HOSPITALISATION)
@RestController
@RequestMapping("/api/hospitalisation")
public class HospitalisationController {
    private final HospitalisationService hospitalisation;

    public HospitalisationController(HospitalisationService hospitalisation) { this.hospitalisation = hospitalisation; }

    @GetMapping("/plan")
    public Plan plan() { return hospitalisation.plan(); }

    @PostMapping("/unites")
    @ResponseStatus(HttpStatus.CREATED)
    public Plan creerUnite(@RequestBody FicheUnite fiche) { return hospitalisation.creerUnite(fiche); }

    @PutMapping("/unites/{id}")
    public Plan modifierUnite(@PathVariable Long id, @RequestBody FicheUnite fiche) { return hospitalisation.modifierUnite(id, fiche); }

    @PostMapping("/chambres")
    @ResponseStatus(HttpStatus.CREATED)
    public Plan creerChambre(@RequestBody FicheChambre fiche) { return hospitalisation.creerChambre(fiche); }

    @PutMapping("/chambres/{id}")
    public Plan modifierChambre(@PathVariable Long id, @RequestBody FicheChambre fiche) {
        return hospitalisation.modifierChambre(id, fiche);
    }

    @PostMapping("/lits")
    @ResponseStatus(HttpStatus.CREATED)
    public Plan creerLit(@RequestBody FicheLit fiche) { return hospitalisation.creerLit(fiche); }

    @PutMapping("/lits/{id}")
    public Plan renommerLit(@PathVariable Long id, @RequestBody FicheLit fiche) { return hospitalisation.renommerLit(id, fiche); }

    @PostMapping("/lits/{id}/etat")
    public Plan changerEtat(@PathVariable Long id, @RequestBody ChangementEtat demande) {
        return hospitalisation.changerEtat(id, demande);
    }

    @GetMapping("/sejours")
    public ResponseEntity<List<ResumeSejour>> sejours(@RequestParam(defaultValue = "true") boolean enCours,
                                                      @RequestParam(defaultValue = "") String recherche,
                                                      @RequestParam(defaultValue = "0") int page) {
        var resultat = hospitalisation.sejours(enCours, recherche, page);
        return ResponseEntity.ok().header("X-Has-Next-Page", Boolean.toString(resultat.hasNext())).body(resultat.getContent());
    }

    @GetMapping("/sejours/{id}")
    public Dossier sejour(@PathVariable Long id) { return hospitalisation.consulter(id); }

    @PostMapping("/sejours")
    @ResponseStatus(HttpStatus.CREATED)
    public Dossier admettre(@RequestBody Admission demande, @AuthenticationPrincipal Utilisateur auteur) {
        return hospitalisation.admettre(demande, auteur.getId());
    }

    @PostMapping("/sejours/{id}/transfert")
    public Dossier transferer(@PathVariable Long id, @RequestBody Transfert demande, @AuthenticationPrincipal Utilisateur auteur) {
        return hospitalisation.transferer(id, demande, auteur.getId());
    }

    @PostMapping("/sejours/{id}/sortie")
    public Dossier sortir(@PathVariable Long id, @RequestBody Sortie demande, @AuthenticationPrincipal Utilisateur auteur) {
        return hospitalisation.sortir(id, demande, auteur.getId());
    }

    @PostMapping("/sejours/{id}/actes")
    public Dossier ajouterActe(@PathVariable Long id, @RequestBody NouvelActe demande, @AuthenticationPrincipal Utilisateur auteur) {
        return hospitalisation.ajouterActe(id, demande, auteur.getId());
    }

    @PostMapping("/sejours/{id}/actes/{acte}/annuler")
    public Dossier annulerActe(@PathVariable Long id, @PathVariable Long acte, @RequestBody FacturationService.Annulation demande,
                               @AuthenticationPrincipal Utilisateur auteur) {
        return hospitalisation.annulerActe(id, acte, demande, auteur.getId());
    }

    @PostMapping("/sejours/{id}/paiements")
    public Dossier encaisser(@PathVariable Long id, @RequestBody FacturationService.Encaissement demande,
                             @AuthenticationPrincipal Utilisateur caissier) {
        return hospitalisation.encaisser(id, demande, caissier.getId());
    }

    @PostMapping("/sejours/{id}/paiements/{reglement}/annuler")
    public Dossier annulerReglement(@PathVariable Long id, @PathVariable Long reglement,
                                    @RequestBody FacturationService.Annulation demande, @AuthenticationPrincipal Utilisateur caissier) {
        return hospitalisation.annulerReglement(id, reglement, demande, caissier.getId());
    }
}
