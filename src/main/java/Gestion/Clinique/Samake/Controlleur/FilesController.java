package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.config.Acces;

import Gestion.Clinique.Samake.Model.FileInfo;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Service.FilesStorageService;
import Gestion.Clinique.Samake.messags.ResponseMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.MvcUriComponentsBuilder;

import java.util.ArrayList;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Acces(Acces.Perimetre.STRUCTURE)
@Controller
public class FilesController {

    @Autowired
    FilesStorageService storageService;

    @PostMapping("/upload")
    public ResponseEntity<ResponseMessage> uploadFiles(@RequestParam("files") MultipartFile[] files) {
        String message = "";
        try {
            List<String> fileNames = new ArrayList<>();

            for (MultipartFile file : files) {
                fileNames.add(storageService.save(file));
            }

            message = "Uploaded the files successfully: " + fileNames;
            return ResponseEntity.status(HttpStatus.OK).body(new ResponseMessage(message));
        } catch (Exception e) {
            message = "Fail to upload files!";
            return ResponseEntity.status(HttpStatus.EXPECTATION_FAILED).body(new ResponseMessage(message));
        }
    }

    @GetMapping("/files")
    public ResponseEntity<List<FileInfo>> getListFiles() {
        try (var paths = storageService.loadAll()) {
            return ResponseEntity.ok(paths.map(path -> {
                String filename = path.getFileName().toString();
                String url = MvcUriComponentsBuilder
                        .fromMethodName(FilesController.class, "getFile", filename, null).build().encode().toUriString();
                FileInfo fileInfo = new FileInfo();
                fileInfo.setName(filename);
                fileInfo.setUrl(url);
                return fileInfo;
            }).toList());
        }
    }

    @GetMapping("/files/{filename:.+}")
    public ResponseEntity<Resource> getFile(@PathVariable String filename,
                                            @AuthenticationPrincipal Utilisateur utilisateur) {
        if (utilisateur == null || (!utilisateur.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()))
                && (utilisateur.getPhotos() == null || !filename.equals(utilisateur.getPhotos().getName())))) {
            return ResponseEntity.notFound().build();
        }

        Resource file = storageService.load(filename);
        if (file == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.getFilename(), StandardCharsets.UTF_8).build().toString())
                .body(file);
    }
}
