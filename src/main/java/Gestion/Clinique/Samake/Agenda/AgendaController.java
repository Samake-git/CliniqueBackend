package Gestion.Clinique.Samake.Agenda;

import Gestion.Clinique.Samake.Agenda.AgendaService.*;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.config.ModuleRequis;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/agenda")
@ModuleRequis(ModuleStructure.RENDEZ_VOUS)
public class AgendaController {
    private final AgendaService agenda;

    public AgendaController(AgendaService agenda) { this.agenda = agenda; }

    @GetMapping
    public Semaine semaine(@RequestParam(required = false) LocalDate du, @RequestParam(required = false) LocalDate au,
                           @RequestParam(required = false) Long medecinId) { return agenda.semaine(du, au, medecinId); }

    @GetMapping("/a-confirmer")
    public List<Rdv> aConfirmer(@RequestParam(required = false) Long medecinId) { return agenda.aConfirmer(medecinId); }

    @GetMapping("/heures")
    public Journee heures(@RequestParam Long medecinId, @RequestParam LocalDate jour, @RequestParam(required = false) Integer duree,
                          @RequestParam(required = false) Integer ignorer) { return agenda.heures(medecinId, jour, duree, ignorer); }

    @GetMapping("/patients/{id}")
    public List<Rdv> duPatient(@PathVariable Long id) { return agenda.duPatient(id); }

    @PostMapping("/rendez-vous")
    @ResponseStatus(HttpStatus.CREATED)
    public Rdv prendre(@RequestBody Demande demande, @AuthenticationPrincipal Utilisateur moi) { return agenda.prendre(demande, moi); }

    @PutMapping("/rendez-vous/{id}")
    public Rdv deplacer(@PathVariable int id, @RequestBody Demande demande) { return agenda.deplacer(id, demande); }

    @PutMapping("/rendez-vous/{id}/confirmer")
    public Rdv confirmer(@PathVariable int id) { return agenda.confirmer(id); }

    @PutMapping("/rendez-vous/{id}/annuler")
    public Rdv annuler(@PathVariable int id, @RequestBody Motif motif) { return agenda.annuler(id, motif.motif()); }

    @PutMapping("/rendez-vous/{id}/absent")
    public Rdv absent(@PathVariable int id) { return agenda.absent(id); }

    @PutMapping("/rendez-vous/{id}/rappel")
    public Rdv rappele(@PathVariable int id, @AuthenticationPrincipal Utilisateur moi) { return agenda.rappele(id, moi); }

    @PutMapping("/rendez-vous/{id}/arrivee")
    public Rdv arrive(@PathVariable int id, @RequestBody Arrivee demande, @AuthenticationPrincipal Utilisateur moi) throws Exception {
        return agenda.arrive(id, demande, moi);
    }

    @PostMapping("/plages")
    @ResponseStatus(HttpStatus.CREATED)
    public PlagesCreees creerPlages(@RequestBody DemandePlages demande, @AuthenticationPrincipal Utilisateur moi) { return agenda.creerPlages(demande, moi); }

    @PutMapping("/plages/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void modifierPlage(@PathVariable Long id, @RequestBody DemandePlages demande, @AuthenticationPrincipal Utilisateur moi) {
        agenda.modifierPlage(id, demande, moi);
    }

    @DeleteMapping("/plages/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimerPlage(@PathVariable Long id, @AuthenticationPrincipal Utilisateur moi) { agenda.supprimerPlage(id, moi); }
}
