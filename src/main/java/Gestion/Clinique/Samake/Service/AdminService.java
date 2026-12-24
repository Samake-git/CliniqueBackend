package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Model.*;
import Gestion.Clinique.Samake.Repository.PatientRepository;
import Gestion.Clinique.Samake.Repository.RoleRepository;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class AdminService {

    private static final Logger logger = LoggerFactory.getLogger(AdminService.class);

    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private Gestion.Clinique.Samake.Journal.JournalService journal;

    @Autowired
    private UtilisateurRepository utilisateurRepository;
    @Autowired
    private Gestion.Clinique.Samake.Repository.StructureRepository structures;
    @Autowired
    private Gestion.Clinique.Samake.config.StructureSchemaMigration.MigrationState structureMigration;
    private  RoleRepository roleRepository;
    @Autowired
    private  PatientRepository patientRepository;

    @Autowired
    private JavaMailSender mailSender;

    @Value("${keneyaso.mail.enabled:false}")
    private boolean mailEnabled;

    @Value("${keneyaso.mail.from:}")
    private String mailFrom;

    @Value("${keneyaso.admin.email:}")
    private String adminEmail;

    @Value("${keneyaso.admin.password:}")
    private String adminPassword;

    @Autowired
    public AdminService(RoleRepository roleRepository) {
        this.roleRepository = roleRepository;
    }


    public String ajouterRoleType(RoleType roleType) {
        Optional<RoleType> existingRole = roleRepository.findByNom(roleType.getNom());
        if (existingRole.isPresent()) {
            return "Le rôle " + roleType.getNom() + " existe déjà.";
        } else {
            roleRepository.save(roleType);
            return "Rôle ajouté avec succès!";
        }
    }

    public List<Patient> listerTousLesPatients() {
        return patientRepository.findAll(); // Récupère tous les patients
    }

    @Transactional
    public String supprimerPatient(Long patientId) {
        Optional<Utilisateur> utilisateurOptional = utilisateurRepository.findById(patientId);

        if (utilisateurOptional.isPresent() && utilisateurOptional.get() instanceof Patient) {
            try {
                utilisateurRepository.deleteById(patientId);
                utilisateurRepository.flush();
            } catch (org.springframework.dao.DataIntegrityViolationException e) {
                throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,
                        "Ce patient a déjà des visites, des examens ou des factures : sa fiche ne se supprime pas. Pour un doublon, utilisez la fusion de fiches.");
            }
            return "Patient supprimé avec succès!";
        } else {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Patient introuvable.");
        }
    }

    // Nouvelle méthode pour vérifier si un rôle existe
    public boolean existeRole(String nom) {
        return roleRepository.findByNom(nom).isPresent();
    }


    public String modifierRoleType(Long id, RoleType roleTypeDetails) {
        return roleRepository.findById(id)
                .map(roleType -> {
                    roleType.setNom(roleTypeDetails.getNom());
                    roleRepository.save(roleType);
                    return "Role modifié avec succès!";
                }).orElseThrow(() -> new RuntimeException("Role n'existe pas"));
    }

    public String supprimerRoleType(Long id) {
        Optional<RoleType> roleTypeOptional = roleRepository.findById(id);

        if (roleTypeOptional.isPresent()) {
            roleRepository.deleteById(id);
            return "Role supprimé avec succès!";
        } else {
            return "Aucun role trouvé avec l'id fourni.";
        }
    }

    public long getTotalPatients() {
        return patientRepository.count();
    }

    public List<RoleType> lireRoleTypes() {
        return roleRepository.findAll();  // Renvoie tous les rôles disponibles
    }

    public List<Utilisateur> listUtilisateurs() {
        return utilisateurRepository.findAll();
    }

    // Méthode pour obtenir le total des utilisateurs ayant le rôle PATIENT
    public long countPatients() {
        return patientRepository.count();
    }

    public List<Utilisateur> listUtilisateursPatient() {
        Optional<RoleType> patientRole = roleRepository.findByNom("PATIENT");
        return utilisateurRepository.findAllByRoleType(patientRole);
    }


    @Transactional
    public String supprimerUtilisateur(Long id) {
        Optional<Utilisateur> utilisateurOptional = utilisateurRepository.findById(id);

        if (utilisateurOptional.isPresent()) {
            utilisateurRepository.deleteById(id);
            return "Utilisateur supprimé avec succès!";
        } else {
            return "Aucun utilisateur trouvé avec l'id fourni.";
        }
    }

    public void desactiverComptePatient(Long PatientId) {
        Optional<Patient> patientOptional = patientRepository.findById(PatientId);
        patientOptional.ifPresent(patient -> {
            patient.setStatus(StatusCompte.DESACTIVE);
            patientRepository.save(patient);
        });
    }

    public Optional<Admin> findAdminByUsername(String username) {
        Optional<Utilisateur> utilisateur = utilisateurRepository.findByEmail(username);
        if (utilisateur.isPresent() && utilisateur.get() instanceof Admin) {
            return Optional.of((Admin) utilisateur.get());
        }
        return Optional.empty();
    }

    @Transactional
    public Utilisateur ajouterUtilisateurs(Utilisateur utilisateur) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken) {
            throw new RuntimeException("Utilisateur non authentifié");
        }

        String adminUsername = authentication.getName();
        Utilisateur admin = utilisateurRepository.findByEmail(adminUsername)
                .orElseThrow(() -> new RuntimeException("Administrateur non trouvé avec le nom d'utilisateur : " + adminUsername));

        // Vérifier que l'email et le mot de passe sont non nuls et non vides
        if ( utilisateur.getEmail() == null ||  utilisateur.getEmail().isEmpty()) {
            throw new IllegalArgumentException("L'email ne peut pas être vide.");
        }
        if ( utilisateur.getPassword() == null ||  utilisateur.getPassword() .isEmpty()) {
            throw new IllegalArgumentException("Le mot de passe ne peut pas être vide.");
        }

        String motDePasseClair = utilisateur.getPassword();
        utilisateur.setNom(utilisateur.getNom());
        utilisateur.setPrenom(utilisateur.getPrenom());
        utilisateur.setUsername(utilisateur.getUsername());
        utilisateur.setSexe(utilisateur.getSexe());
        utilisateur.setPhotos(utilisateur.getPhotos());
        utilisateur.setPhone(utilisateur.getPhone());
        utilisateur.setAdresse(utilisateur.getAdresse());
        utilisateur.setEmail(utilisateur.getEmail());
        utilisateur.setSpecialite(utilisateur.getSpecialite());
        utilisateur.setDepartement(utilisateur.getDepartement());
        utilisateur.setRoleType(utilisateur.getRoleType());

        utilisateur.setPassword(passwordEncoder.encode(motDePasseClair));
        utilisateurRepository.save(utilisateur);

        envoyerEmailConfirmation(utilisateur);
        return utilisateur;
    }

    @Transactional
    public Utilisateur modifierUtilisateur(Long id, Utilisateur utilisateurModifie) {
        Utilisateur utilisateur = utilisateurRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Utilisateur non trouvé avec l'ID : " + id));

        utilisateur.setNom(utilisateurModifie.getNom());
        utilisateur.setPrenom(utilisateurModifie.getPrenom());
        utilisateur.setUsername(utilisateurModifie.getUsername());
        utilisateur.setSexe(utilisateurModifie.getSexe());
        utilisateur.setPhotos(utilisateurModifie.getPhotos());
        utilisateur.setPhone(utilisateurModifie.getPhone());
        utilisateur.setAdresse(utilisateurModifie.getAdresse());
        utilisateur.setEmail(utilisateurModifie.getEmail());
        utilisateur.setSpecialite(utilisateurModifie.getSpecialite());
        utilisateur.setDepartement(utilisateurModifie.getDepartement());
        utilisateur.setRoleType(utilisateurModifie.getRoleType());

        return utilisateurRepository.save(utilisateur);
    }



    @Transactional
    public Patient AjouterPatient(Patient patient) {

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken) {
            throw new RuntimeException("Utilisateur non authentifié");
        }

        String adminUsername = authentication.getName();
        Utilisateur admin = utilisateurRepository.findByEmail(adminUsername)
                .orElseThrow(() -> new RuntimeException("Administrateur non trouvé avec le nom d'utilisateur : " + adminUsername));

        // Vérifier que l'email et le mot de passe sont non nuls et non vides
        if (patient.getEmail() == null || patient.getEmail().isEmpty()) {
            throw new IllegalArgumentException("L'email ne peut pas être vide.");
        }
        if (patient.getPassword() == null ||patient.getPassword().isEmpty()) {
            throw new IllegalArgumentException("Le mot de passe ne peut pas être vide.");
        }

        try {
            RoleType patientRole = roleRepository.findByNom("PATIENT")
                    .orElseGet(() -> roleRepository.save(new RoleType("PATIENT")));

            // Vérification si le RoleType est null
            if (patientRole == null) {
                throw new IllegalStateException("Le rôle 'PATIENT' n'a pas pu être trouvé ou créé.");
            }

            // Assigner le rôle patient avant la sauvegarde
            patient.setRoleType(patientRole);
            String motDePasseClair = patient.getPassword();
            patient.setNom(patient.getNom());
            patient.setPrenom(patient.getPrenom());
            patient.setUsername(patient.getUsername());
            patient.setSexe(patient.getSexe());
            patient.setPhotos(patient.getPhotos());
            patient.setPhone(patient.getPhone());
            patient.setAdresse(patient.getAdresse());
            patient.setEmail(patient.getEmail());
            patient.setAge(patient.getAge());
            patient.setEthenie(patient.getEthenie());
            patient.setPoids(patient.getPoids());
            patient.setStatus(StatusCompte.ACTIVE);

            // Encoder le mot de passe
            patient.setPassword(passwordEncoder.encode(motDePasseClair));
            utilisateurRepository.save(patient);

            // Envoi de l'email de confirmation après la sauvegarde
            envoyerEmailConfirmation(patient);

            return patient;

        } catch (Exception e) {
            throw new RuntimeException("Erreur lors de l'ajout du patient: " + e.getMessage());
        }
    }

    @Transactional
    public Patient modifierPatient(Long patientId, Patient patientModifie) {
        // Vérification de l'authentification
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken) {
            throw new RuntimeException("Utilisateur non authentifié");
        }
        String nouveauMotDePasse = patientModifie.getPassword();
        if (nouveauMotDePasse != null && !nouveauMotDePasse.isEmpty()
                && authentication.getAuthorities().stream().noneMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()))) {
            throw new AccessDeniedException("La réinitialisation du mot de passe est réservée aux administrateurs.");
        }

        // Vérifier si le patient existe

        // Vérifier si le patient existe
        Utilisateur utilisateurExistant = utilisateurRepository.findById(patientId)
                .orElseThrow(() -> new RuntimeException("Patient introuvable avec l'ID : " + patientId));

        // Vérifiez si l'utilisateur est un Patient
        if (!(utilisateurExistant instanceof Patient)) {
            throw new RuntimeException("L'utilisateur trouvé n'est pas un patient.");
        }

        Patient patientExistant = (Patient) utilisateurExistant;
        var avant = Gestion.Clinique.Samake.Journal.JournalService.fiche(patientExistant);
        // Groupe sanguin et poids relèvent du dossier médical : seuls ceux qui le tiennent (ou la direction) les changent.
        boolean soignant = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()) || "DOSSIER.UPDATE".equals(a.getAuthority()));
        String groupeAvant = patientExistant.getGroupeSanguin(), poidsAvant = patientExistant.getPoids();
        // Mettre à jour les informations du patient
        patientExistant.setNom(patientModifie.getNom());
        patientExistant.setPrenom(patientModifie.getPrenom());
        // Identifiant et e-mail vides : on garde ceux du compte (l'e-mail technique d'un patient sans e-mail).
        if (patientModifie.getUsername() != null && !patientModifie.getUsername().isBlank()) {
            patientExistant.setUsername(patientModifie.getUsername().trim());
        }
        if (patientModifie.getEmail() != null && !patientModifie.getEmail().isBlank()) {
            patientExistant.setEmail(patientModifie.getEmail().trim());
        }
        patientExistant.setPhone(patientModifie.getPhone());
        patientExistant.setSexe(patientModifie.getSexe());
        patientExistant.setAdresse(patientModifie.getAdresse());
        Gestion.Clinique.Samake.Dossier.IdentiteClinique.recopier(patientModifie, patientExistant);
        patientExistant.setPoids(patientModifie.getPoids());
        patientExistant.setEthenie(patientModifie.getEthenie());
        if (patientModifie.getPhotos() != null) {
            patientExistant.setPhotos(patientModifie.getPhotos());
        }

        if (!soignant) {
            patientExistant.setGroupeSanguin(groupeAvant);
            patientExistant.setPoids(poidsAvant);
        }

        // Si un nouveau mot de passe est fourni, mettre à jour le mot de passe
        if (nouveauMotDePasse != null && !nouveauMotDePasse.isEmpty()) {
            patientExistant.setPassword(passwordEncoder.encode(nouveauMotDePasse));
        }

        // Sauvegarder les modifications
        Patient enregistre = utilisateurRepository.save(patientExistant);
        String changements = Gestion.Clinique.Samake.Journal.JournalService.differences(avant, Gestion.Clinique.Samake.Journal.JournalService.fiche(enregistre));
        if (nouveauMotDePasse != null && !nouveauMotDePasse.isEmpty())
            changements = (changements.isEmpty() ? "" : changements + " ; ") + "Mot de passe du portail changé";
        if (!changements.isEmpty()) journal.tracer(Gestion.Clinique.Samake.Journal.JournalService.PATIENT, enregistre.getId(), "MODIFICATION", changements);
        return enregistre;

    }


    public void envoyerEmailConfirmation(Utilisateur utilisateur) {
        if (!mailEnabled) {
            return;
        }
        SimpleMailMessage message = new SimpleMailMessage();
        if (!mailFrom.isBlank()) {
            message.setFrom(mailFrom);
        }
        message.setTo(utilisateur.getEmail());
        message.setSubject("Compte créé avec succès");
        message.setText("Bonjour, votre compte Keneyaso a été créé. " +
                "Contactez votre établissement pour obtenir vos instructions de connexion.");
        try {
            mailSender.send(message);
        } catch (MailException e) {
            logger.warn("Le compte a été créé mais son e-mail de confirmation n'a pas pu être envoyé.");
        }
    }


    public String modifiermotDePasse(String username, String NouveaumotDePasse) {
        Utilisateur utilisateur = utilisateurRepository.findByEmail(username)
                .orElseThrow(() -> new RuntimeException("Utilisateur non trouvé: " + username));

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!authentication.getName().equals(username)) {
            throw new IllegalStateException("Vous n'êtes pas autorisé à modifier ce mot de passe");
        }

        utilisateur.setPassword(passwordEncoder.encode(NouveaumotDePasse));
        utilisateurRepository.save(utilisateur);

        return "Mot de passe mis à jour avec succès pour l'utilisateur: " + username;
    }


    public String modifierusername(Long id, String username) {
        return utilisateurRepository.findById(id)
                .map(utilisateur -> {
                    utilisateur.setUsername(username);
                    utilisateurRepository.save(utilisateur);
                    return "Username modifié avec succès!";
                }).orElseThrow(() -> new RuntimeException("Utilisateur n'existe pas"));
    }


    public String modifierAdmin(Long id, Admin adminDetails) {
        Admin admin = (Admin) utilisateurRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Utilisateur non trouvé avec id : " + id));

        admin.setUsername(adminDetails.getUsername());
        admin.setPassword(passwordEncoder.encode(adminDetails.getPassword()));
        utilisateurRepository.save(admin);
        return "Admin modifié avec succès!";
    }



    @PostConstruct
    public void initAdmin() {
        Gestion.Clinique.Samake.SecurityConfig.StructureContext.set(1L);
        try {
        if (!structures.existsById(1L)) {
            Structure historique = new Structure();
            historique.setNom("Clinique Keneyaso");
            historique.setModules(java.util.EnumSet.allOf(ModuleStructure.class));
            structures.save(historique);
        } else if (structureMigration.initializeLegacyModules()) {
            Structure historique = structures.findById(1L).orElseThrow();
            historique.setModules(java.util.EnumSet.allOf(ModuleStructure.class));
            historique.setActive(true);
            structures.save(historique);
        }
        if (adminEmail.isBlank() != adminPassword.isBlank()) {
            throw new IllegalStateException("KENEYASO_ADMIN_EMAIL et KENEYASO_ADMIN_PASSWORD doivent être renseignées ensemble.");
        }

        for (String nom : List.of("PATIENT", "MEDECIN", "RECEPTIONNISTE", "LABORANTIN", "INFIRMIER", "SAGE_FEMME", "KINESITHERAPEUTE", "CAISSIER", "PHARMACIEN", "COMPTABLE")) {
            roleRepository.findByNom(nom).orElseGet(() -> roleRepository.save(new RoleType(nom)));
        }
        RoleType adminRole = roleRepository.findByNom("ADMIN")
                .orElseGet(() -> roleRepository.save(new RoleType("ADMIN")));
        if (adminEmail.isBlank() || !utilisateurRepository.findByRoleType(adminRole).isEmpty()) {
            return;
        }

        Admin admin = new Admin();
        admin.setPrenom("Administration");
        admin.setNom("Keneyaso");
        admin.setUsername(adminEmail.trim());
        admin.setPassword(passwordEncoder.encode(adminPassword));
        admin.setRoleType(adminRole);
        admin.setEmail(adminEmail.trim());
        utilisateurRepository.save(admin);
        } finally {
            Gestion.Clinique.Samake.SecurityConfig.StructureContext.clear();
        }
    }


}
