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
import java.util.Set;

@Service
@RequiredArgsConstructor
public class StructureProvisioning {
    private final EntityManagerFactory factory;
    private final RoleRepository roles;
    private final PasswordEncoder passwords;
    /** Types proposés à l'inscription et dans les paramètres de la structure. */
    public static final Set<String> TYPES = Set.of("Clinique", "Hôpital", "Centre de santé", "Laboratoire", "Cabinet");

    /** Coordonnées facultatives saisies à l'inscription. */
    public record Coordonnees(String typeStructure, String telephone, String adresse) {
        static final Coordonnees AUCUNE = new Coordonnees(null, null, null);
    }

    public Structure creer(Creation demande) {
        return creer(demande, Coordonnees.AUCUNE);
    }

    public Structure creer(Creation demande, Coordonnees coordonnees) {
        String type = vide(coordonnees.typeStructure());
        String telephone = vide(coordonnees.telephone());
        String adresse = vide(coordonnees.adresse());
        if (type != null && !TYPES.contains(type) || telephone != null && telephone.length() > 40
                || adresse != null && adresse.length() > 255)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Type, téléphone ou adresse invalide.");
        if (demande.nom() == null || demande.nom().isBlank() || demande.nom().length() > 180
                || demande.email() == null || !demande.email().trim().matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")
                || demande.password() == null || demande.password().length() < 12 || demande.password().length() > 72
                || demande.modules() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Indiquez le nom de la structure, une adresse e-mail valide et un mot de passe de 12 à 72 caractères.");
        String email = demande.email().trim().toLowerCase(java.util.Locale.ROOT);
        var role = roles.findByNom("ADMIN").orElseThrow();
        var manager = factory.createEntityManager();
        var transaction = manager.getTransaction();
        try {
            transaction.begin();
            Number existants = (Number) manager.createNativeQuery("select count(*) from utilisateur where lower(email) = ?")
                .setParameter(1, email).getSingleResult();
            if (existants.longValue() > 0) throw new IllegalStateException("Adresse déjà utilisée");
            Structure structure = new Structure();
            structure.setNom(demande.nom().trim());
            structure.setModules(new HashSet<>(demande.modules()));
            structure.setAbonnementJusquau(demande.jusquau());
            structure.setTypeStructure(type);
            structure.setTelephone(telephone);
            structure.setAdresse(adresse);
            manager.persist(structure);
            manager.flush();
            // Bootstrap the first account atomically with its structure; no tenant session exists yet.
            manager.createNativeQuery("insert into utilisateur (tenant_id, structure_id, email, password, nom, prenom, role_id) values (?, ?, ?, ?, ?, ?, ?)")
                .setParameter(1, structure.getId()).setParameter(2, structure.getId())
                .setParameter(3, email).setParameter(4, passwords.encode(demande.password()))
                .setParameter(5, "Administration").setParameter(6, structure.getNom()).setParameter(7, role.getId()).executeUpdate();
            transaction.commit();
            return structure;
        } catch (RuntimeException exception) {
            if (transaction.isActive()) transaction.rollback();
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Création impossible. Vérifiez que l’email est disponible.");
        } finally { manager.close(); }
    }

    private static String vide(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.trim();
    }

}
