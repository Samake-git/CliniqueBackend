package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Model.Departement;
import Gestion.Clinique.Samake.Model.RoleType;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.DepartementRepository;
import Gestion.Clinique.Samake.Repository.RoleRepository;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import Gestion.Clinique.Samake.SecurityConfig.Permission;
import Gestion.Clinique.Samake.Service.AccesPortailPatient;
import Gestion.Clinique.Samake.Service.AdminService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.*;

/**
 * Création d'un compte du personnel depuis l'assistant, avec les règles de l'écran « Personnel » : rôle système (jamais
 * PATIENT), e-mail et identifiant uniques, département obligatoire, droits du rôle (plus ceux demandés en supplément,
 * sauf ceux interdits au rôle). Le mot de passe est provisoire : la personne doit le changer à sa première connexion.
 */
@Service
@RequiredArgsConstructor
public class CreationPersonnel {
    /** Domaine des comptes sans e-mail réel : la personne se connecte avec son identifiant. */
    static final String DOMAINE_TECHNIQUE = "@personnel.keneyaso.invalid";

    private final UtilisateurRepository utilisateurs;
    private final RoleRepository roles;
    private final DepartementRepository departements;
    private final PasswordEncoder encodeur;
    private final AdminService admin;
    private final JdbcTemplate jdbc;

    public record Compte(Utilisateur utilisateur, String identifiant, String motDePasse) {}

    public record Demande(String prenom, String nom, String sexe, String role, String telephone, String email,
                          Long departementId, String nouveauDepartement, String specialite, Set<String> droitsEnPlus) {}

    @Transactional(timeout = 10)
    public Compte creer(Demande d) {
        if (d.role() == null || "PATIENT".equals(d.role())) throw new IllegalArgumentException("Choisissez un rôle du personnel.");
        if (d.email() != null && pris(d.email())) throw new IllegalArgumentException("Cette adresse e-mail est déjà utilisée par un autre compte.");
        Utilisateur u = new Utilisateur();
        u.setPrenom(d.prenom());
        u.setNom(d.nom());
        u.setSexe(d.sexe());
        u.setPhone(d.telephone() == null ? "" : d.telephone());
        u.setAdresse("");
        u.setSpecialite(d.specialite());
        String identifiant = identifiantLibre(d.prenom(), d.nom());
        u.setUsername(identifiant);
        u.setEmail(d.email() != null ? d.email().toLowerCase(Locale.ROOT) : identifiant + DOMAINE_TECHNIQUE);
        RoleType role = roles.findByNom(d.role()).orElseGet(() -> roles.save(new RoleType(d.role())));
        u.setRoleType(role);
        if (d.droitsEnPlus() != null && !d.droitsEnPlus().isEmpty() && !"ADMIN".equals(d.role())) {
            Set<String> droits = new TreeSet<>();
            Permission.defaultsForRole(d.role()).forEach(p -> droits.add(p.code()));
            d.droitsEnPlus().stream().map(Permission::fromCode).flatMap(Optional::stream)
                .filter(p -> !Permission.interditPourRole(p, d.role())).forEach(p -> droits.add(p.code()));
            u.appliquerPermissions(droits);
        }
        Departement dep;
        if (d.departementId() != null) dep = departements.findById(d.departementId()).orElseThrow(() -> new IllegalArgumentException("Département introuvable."));
        else {
            dep = new Departement();
            dep.setNom(d.nouveauDepartement() == null ? "Général" : d.nouveauDepartement());
            dep = departements.save(dep);
        }
        u.setDepartement(dep);
        String motDePasse = AccesPortailPatient.motDePasseProvisoire();
        u.setPassword(encodeur.encode(motDePasse));
        u.setMotDePasseProvisoire(true);
        utilisateurs.save(u);
        if (d.email() != null) admin.envoyerEmailConfirmation(u);
        return new Compte(u, d.email() != null ? d.email().toLowerCase(Locale.ROOT) : identifiant, motDePasse);
    }

    /** Vrai si l'adresse ou l'identifiant sert déjà, toutes structures confondues (la connexion les cherche partout). */
    boolean pris(String identifiant) {
        Integer n = jdbc.queryForObject("select count(*) from utilisateur where lower(email) = lower(?) or lower(username) = lower(?)",
            Integer.class, identifiant, identifiant);
        return n != null && n > 0;
    }

    /** « Awa Traoré » → awa.traore, puis awa.traore2… si déjà pris. */
    String identifiantLibre(String prenom, String nom) {
        String base = (ascii(prenom) + "." + ascii(nom)).replaceAll("^\\.|\\.$", "");
        if (base.length() < 3) base = "agent";
        String identifiant = base;
        for (int i = 2; pris(identifiant) || pris(identifiant + DOMAINE_TECHNIQUE); i++) identifiant = base + i;
        return identifiant;
    }

    private static String ascii(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
