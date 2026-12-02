package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Model.*;
import Gestion.Clinique.Samake.Repository.RoleRepository;
import Gestion.Clinique.Samake.Controlleur.PlateformeController.Creation;
import jakarta.persistence.EntityManagerFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.HashSet;

@Service
@RequiredArgsConstructor
public class StructureProvisioning {
    private final EntityManagerFactory factory;
    private final RoleRepository roles;
    private final PasswordEncoder passwords;
    public Structure creer(Creation demande) {
        if (demande.nom() == null || demande.nom().isBlank() || demande.nom().length() > 180
                || demande.email() == null || !demande.email().matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")
                || demande.password() == null || demande.password().length() < 12 || demande.password().length() > 72
                || demande.modules() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var role = roles.findByNom("ADMIN").orElseThrow();
        var manager = factory.createEntityManager();
        var transaction = manager.getTransaction();
        try {
            transaction.begin();
            Structure structure = new Structure();
            structure.setNom(demande.nom().trim());
            structure.setModules(new HashSet<>(demande.modules()));
            structure.setAbonnementJusquau(demande.jusquau());
            manager.persist(structure);
            manager.flush();
            // Bootstrap the first account atomically with its structure; no tenant session exists yet.
            manager.createNativeQuery("insert into utilisateur (tenant_id, structure_id, email, password, nom, prenom, role_id) values (?, ?, ?, ?, ?, ?, ?)")
                .setParameter(1, structure.getId()).setParameter(2, structure.getId())
                .setParameter(3, demande.email().trim()).setParameter(4, passwords.encode(demande.password()))
                .setParameter(5, "Administration").setParameter(6, structure.getNom()).setParameter(7, role.getId()).executeUpdate();
            transaction.commit();
            return structure;
        } catch (RuntimeException exception) {
            if (transaction.isActive()) transaction.rollback();
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Création impossible. Vérifiez que l’email est disponible.");
        } finally { manager.close(); }
    }

}
