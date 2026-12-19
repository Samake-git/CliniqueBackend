package Gestion.Clinique.Samake.Caisse;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.config.ModuleRequis;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/** Ouverture, clôture (billetage, écarts, signature) et visa des sessions de caisse. */
@ModuleRequis(ModuleStructure.ACCUEIL)
@RestController
@RequestMapping("/api/caisse/sessions")
public class SessionsCaisseController {
    private final SessionsCaisseService sessions;
    private final CaisseCentraleService centrale;

    public SessionsCaisseController(SessionsCaisseService sessions, CaisseCentraleService centrale) {
        this.sessions = sessions;
        this.centrale = centrale;
    }

    public record Courante(SessionsCaisseService.VueSession session, long fondPropose, Map<String, Integer> coupures) {}

    @GetMapping("/courante")
    public Courante courante(@AuthenticationPrincipal Utilisateur moi) {
        return new Courante(sessions.courante(moi, centrale), sessions.fondPropose(moi.getId()), SessionsCaisseService.COUPURES);
    }

    @PostMapping("/ouvrir")
    public SessionsCaisseService.VueSession ouvrir(@RequestBody(required = false) SessionsCaisseService.Ouverture demande,
                                                   @AuthenticationPrincipal Utilisateur moi) {
        sessions.ouvrir(moi, demande);
        return sessions.courante(moi, centrale);
    }

    @PostMapping("/{id}/cloturer")
    public SessionsCaisseService.VueSession cloturer(@PathVariable Long id, @RequestBody SessionsCaisseService.Cloture demande,
                                                     @AuthenticationPrincipal Utilisateur moi) {
        return sessions.cloturer(id, demande, moi, centrale);
    }

    @PostMapping("/{id}/viser")
    public SessionsCaisseService.VueSession viser(@PathVariable Long id, @RequestBody(required = false) SessionsCaisseService.Visa demande,
                                                  @AuthenticationPrincipal Utilisateur moi) {
        return sessions.viser(id, demande, moi, centrale);
    }

    @GetMapping
    public SessionsCaisseService.Resume liste(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
                                              @AuthenticationPrincipal Utilisateur moi) {
        return sessions.liste(du, au, moi, direction(moi), centrale);
    }

    @GetMapping("/{id}")
    public SessionsCaisseService.VueSession detail(@PathVariable Long id, @AuthenticationPrincipal Utilisateur moi) {
        return sessions.detail(id, moi, direction(moi), centrale);
    }

    private static boolean direction(Utilisateur u) { return u.getRoleType() != null && "ADMIN".equals(u.getRoleType().getNom()); }

    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail erreur(ResponseStatusException exception) { return exception.getBody(); }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail illisible(Exception exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Vérifiez les valeurs saisies.");
    }
}
