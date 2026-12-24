package Gestion.Clinique.Samake.Documents;

import Gestion.Clinique.Samake.Documents.DocumentsMedicauxService.Demande;
import Gestion.Clinique.Samake.Documents.DocumentsMedicauxService.Piece;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.config.ModuleRequis;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/documents-medicaux")
@ModuleRequis(ModuleStructure.CONSULTATIONS)
public class DocumentsMedicauxController {
    private final DocumentsMedicauxService documents;

    public DocumentsMedicauxController(DocumentsMedicauxService documents) { this.documents = documents; }

    public record Motif(String motif) {}

    @GetMapping("/patients/{id}")
    public List<Piece> duPatient(@PathVariable Long id, @AuthenticationPrincipal Utilisateur moi) { return documents.duPatient(id, moi.getId()); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Piece creer(@RequestBody Demande demande, @AuthenticationPrincipal Utilisateur moi) { return documents.creer(demande, moi.getId()); }

    @PostMapping("/{id}/annuler")
    public Piece annuler(@PathVariable Long id, @RequestBody Motif demande, @AuthenticationPrincipal Utilisateur moi) {
        return documents.annuler(id, demande.motif(), moi.getId());
    }

    @GetMapping("/{id}/pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable Long id) { return reponse(documents.pdf(id), "document-" + id + ".pdf"); }

    public static ResponseEntity<byte[]> reponse(byte[] contenu, String nom) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(nom).build().toString()).body(contenu);
    }
}
