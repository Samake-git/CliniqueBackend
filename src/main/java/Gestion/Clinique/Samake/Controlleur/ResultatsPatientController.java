package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import Gestion.Clinique.Samake.SecurityConfig.StructureContext;
import Gestion.Clinique.Samake.Service.ResultatsLaboratoirePatient;
import Gestion.Clinique.Samake.config.ModuleRequis;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/** Espace patient : comptes rendus de laboratoire publiés, téléchargeables en PDF une fois réglés à la caisse. */
@RestController
@RequestMapping("/api/patient/laboratoire/resultats")
@ModuleRequis(ModuleStructure.LABORATOIRE)
public class ResultatsPatientController {
    private final ResultatsLaboratoirePatient resultats;
    private final UtilisateurRepository utilisateurs;

    public ResultatsPatientController(ResultatsLaboratoirePatient resultats, UtilisateurRepository utilisateurs) {
        this.resultats = resultats;
        this.utilisateurs = utilisateurs;
    }

    @GetMapping
    public List<ResultatsLaboratoirePatient.ResultatPatient> lister(@AuthenticationPrincipal Utilisateur principal) {
        return resultats.resultats(patient(principal));
    }

    @GetMapping("/{id}/pdf")
    public ResponseEntity<byte[]> pdf(@AuthenticationPrincipal Utilisateur principal, @PathVariable int id) {
        var document = resultats.pdf(patient(principal), StructureContext.id(), id);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(document.nom()).build().toString())
                .body(document.contenu());
    }

    private Long patient(Utilisateur principal) {
        if (principal == null || !(utilisateurs.findById(principal.getId()).orElse(null) instanceof Patient patient)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Espace réservé aux patients.");
        }
        return patient.getId();
    }
}
