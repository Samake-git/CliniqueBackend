package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.config.ModuleRequis;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.ReferenceLaboratoire;
import Gestion.Clinique.Samake.Service.LaboratoireService;
import Gestion.Clinique.Samake.Service.ImportReferencesLaboratoire;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

@ModuleRequis(ModuleStructure.LABORATOIRE)
@RestController
@RequestMapping("/api/laboratoire/types/{id}/references")
public class ReferencesLaboratoireController {
    private final LaboratoireService labo;

    public ReferencesLaboratoireController(LaboratoireService labo) {
        this.labo = labo;
    }

    @GetMapping
    public List<ReferenceLaboratoire> consulter(@PathVariable int id) {
        return labo.references(id);
    }

    @PutMapping
    public List<ReferenceLaboratoire> enregistrer(@PathVariable int id, @RequestBody List<ReferenceLaboratoire> references) {
        return labo.enregistrerReferences(id, references);
    }

    @GetMapping("/modele")
    public ResponseEntity<String> modele() {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=references-laboratoire.csv")
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8")).body("\uFEFF" + ImportReferencesLaboratoire.ENTETE + "\r\n");
    }

    @PostMapping(value = "/imports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public List<ReferenceLaboratoire> apercu(@PathVariable int id, @RequestParam MultipartFile fichier) throws IOException {
        return labo.apercuImport(id, ImportReferencesLaboratoire.lire(fichier));
    }
}
