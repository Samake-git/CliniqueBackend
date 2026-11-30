package Gestion.Clinique.Samake.Service;

import jakarta.annotation.PostConstruct;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;
import org.springframework.util.FileSystemUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;
import java.util.stream.Stream;

@Service
public class FilesStorageServiceImpl implements FilesStorageService {
    private final Path root = Paths.get("images_du_projet");

    @Override
    public void init() {
        try {
            Files.createDirectories(root); // Ensure directories are created
        } catch (IOException e) {
            throw new RuntimeException("Could not initialize folder for upload!", e);
        }
    }


    @Override
    public String save(MultipartFile file) {
        try {
            Files.createDirectories(root);
            String filename = UUID.randomUUID().toString();
            try (InputStream content = file.getInputStream()) {
                Files.copy(content, root.resolve(filename));
            }
            return filename;
        } catch (IOException e) {
            throw new IllegalStateException("Impossible d'enregistrer le fichier.", e);
        }
    }




    @Override
    public Resource load(String filename) {
        try {
            Path file = root.toAbsolutePath().normalize().resolve(filename).normalize();
            if (!root.toAbsolutePath().normalize().equals(file.getParent())
                    || !filename.equals(file.getFileName().toString())
                    || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                return null;
            }
            return new UrlResource(file.toUri());
        } catch (MalformedURLException e) {
            return null;
        }
    }

    @Override
    public void deleteAll() {
        FileSystemUtils.deleteRecursively(root.toFile());
    }

    @Override
    public Stream<Path> loadAll() {
        try {
            return Files.walk(this.root, 1)
                    .filter(path -> !path.equals(this.root))
                    .map(this.root::relativize);
        } catch (IOException e) {
            throw new RuntimeException("Could not load the files!");
        }
    }

    @PostConstruct
    public void run() {
       // this.deleteAll();
       //this.init();
    }

}
