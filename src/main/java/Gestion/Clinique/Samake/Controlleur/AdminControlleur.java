package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.Dossier.DossierPatientService;
import Gestion.Clinique.Samake.Dossier.IdentiteClinique;
import org.springframework.data.domain.Sort;
import Gestion.Clinique.Samake.DTO.PageResultat;
import Gestion.Clinique.Samake.config.Acces;
import Gestion.Clinique.Samake.DTO.ResponseDTO;
import Gestion.Clinique.Samake.DTO.UtilisateurAdminDTO;
import Gestion.Clinique.Samake.Model.*;
import Gestion.Clinique.Samake.Repository.DepartementRepository;
import Gestion.Clinique.Samake.Repository.RoleRepository;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import Gestion.Clinique.Samake.SecurityConfig.Permission;
import Gestion.Clinique.Samake.Service.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


@RestController
@RequestMapping("/api/admin")

@Acces(Acces.Perimetre.ABONNEMENT_ACTIF)
public class AdminControlleur {

    private static final Set<String> ROLES_SYSTEME = Set.of("ADMIN", "PATIENT", "MEDECIN", "RECEPTIONNISTE", "LABORANTIN", "INFIRMIER", "SAGE_FEMME", "KINESITHERAPEUTE", "CAISSIER", "PHARMACIEN", "COMPTABLE");

    @Autowired
    private DepartementRepository departementRepository;
    @Autowired
    private DepartementService departementService;

    @Autowired
    private UtilisateurRepository utilisateurRepository;

    @Autowired
    private FileInfoService fileInfoService;

    @Autowired
    FilesStorageService storageService;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private AdminService adminService;
    @Autowired
    private DossierPatientService dossiersPatients;
    @Autowired
    private ObjectMapper objectMapper;




    // Endpoint pour obtenir le total des utilisateurs ayant le rôle PATIENT
    @GetMapping("/utilisateurs/patients/count")
    public long getPatientsCount() {
        return adminService.countPatients();
    }


    // Endpoint pour modifier mot de passe

    @PutMapping("/modifierMotDePasse")
    public ResponseEntity<String> modifierMotDePasse(@RequestBody Map<String, String> requestBody) {
        try {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            String username = authentication.getName();
            String nouveauMotDePasse = requestBody.get("nouveauMotDePasse");
            if (nouveauMotDePasse == null || nouveauMotDePasse.isEmpty()) {
                return ResponseEntity.badRequest().body("Le nouveau mot de passe ne peut pas être vide.");
            }
            String message = adminService.modifiermotDePasse(username, nouveauMotDePasse);
            return ResponseEntity.ok(message);
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(e.getMessage());
        }
    }

    // Endpoint pour le Departement

    @GetMapping(path = "/departement/Tous_Afficher")
    public List<Departement> getAllDepartements() {
        return departementService.getAllDepartements();
    }

    @GetMapping("/departement/{id}")
    public Departement getDepartementById(@PathVariable Long id) {
        return departementService.getDepartementById(id);
    }

    @PostMapping(path = "/departement/creer")
    public Departement createDepartement(@RequestBody Departement departement) {
        return departementService.saveDepartement(departement);
    }

    @PutMapping("/departement/modifier/{id}")
    public ResponseEntity<Departement> modifierDepartement(@PathVariable Long id,
                                                           @RequestBody Departement departementModifie) {
        try {
            // Vérifier si le département existe
            Departement existingDepartement = departementService.getDepartementById(id);
            if (existingDepartement == null) {
                return ResponseEntity.notFound().build();
            }

            // Mettre à jour le département
            existingDepartement.setNom(departementModifie.getNom());
            existingDepartement.setDescription(departementModifie.getDescription());

            // Sauvegarder les modifications
            Departement updatedDepartement = departementService.saveDepartement(existingDepartement);

            return ResponseEntity.ok(updatedDepartement);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @DeleteMapping("/departement/supprimer/{id}")
    public ResponseEntity<String> supprimerDepartement(@PathVariable Long id) {
        try {
            departementService.deleteDepartement(id);
            return ResponseEntity.ok("Le département a été supprimé avec succès.");
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(e.getMessage());
        }
    }


    // Endpoint pour le Role

    @PostMapping("/roles/creer")
    public ResponseEntity<RoleType> ajouterRoleType(@RequestBody RoleType roleType) {
        if (estRoleSysteme(roleType.getNom()) || roleType.getNom() == null || roleType.getNom().isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        roleType.setId(null);
        Optional<RoleType> existingRole = roleRepository.findByNom(roleType.getNom());
        if (existingRole.isPresent()) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(existingRole.get());
        } else {
            RoleType savedRole = roleRepository.save(roleType);
            return ResponseEntity.status(HttpStatus.CREATED).body(savedRole);
        }
    }

    @PutMapping("/roles/modifier/{id}")
    public ResponseEntity<ResponseDTO> modifierRole(@PathVariable Long id, @RequestBody RoleType roleTypeDetails) {
        if (estRoleSysteme(roleTypeDetails.getNom()) || roleRepository.findById(id)
                .map(RoleType::getNom).filter(this::estRoleSysteme).isPresent()) {
            return ResponseEntity.badRequest().body(new ResponseDTO("Les rôles système ne peuvent pas être renommés."));
        }
        try {
            String message = adminService.modifierRoleType(id, roleTypeDetails);
            ResponseDTO responseDTO = new ResponseDTO(message);
            return ResponseEntity.ok(responseDTO);
        } catch (RuntimeException e) {
            ResponseDTO responseDTO = new ResponseDTO(e.getMessage());
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(responseDTO);
        }
    }

    @DeleteMapping("/roles/supprimer/{id}")
    public ResponseEntity<ResponseDTO> supprimerRole(@PathVariable Long id) {
        if (roleRepository.findById(id).map(RoleType::getNom).filter(this::estRoleSysteme).isPresent()) {
            return ResponseEntity.badRequest().body(new ResponseDTO("Les rôles système ne peuvent pas être supprimés."));
        }
        try {
            String message = adminService.supprimerRoleType(id);
            ResponseDTO responseDTO = new ResponseDTO(message);
            return ResponseEntity.ok(responseDTO);
        } catch (RuntimeException e) {
            ResponseDTO responseDTO = new ResponseDTO(e.getMessage());
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(responseDTO);
        }
    }

    private boolean estRoleSysteme(String nom) {
        return nom != null && ROLES_SYSTEME.stream().anyMatch(role -> role.equalsIgnoreCase(nom.trim()));
    }

    @GetMapping("/roles/afficher")
    public ResponseEntity<List<RoleType>> lireRoles() {
        List<RoleType> roles = adminService.lireRoleTypes();
        return ResponseEntity.ok(roles);
    }



    // Endpoint pour ajouter Un Utilisateur

    /** Annuaire du personnel paginé par la base. */
    @GetMapping("/utilisateurs/page")
    public PageResultat<UtilisateurAdminDTO> pagePersonnel(@RequestParam(defaultValue = "") String q,
                                                         @RequestParam(defaultValue = "0") int page,
                                                         @RequestParam(defaultValue = "25") int taille) {
        return PageResultat.de(utilisateurRepository.rechercherPersonnel(PageResultat.motif(q),
            PageResultat.demande(page, taille, Sort.by("nom", "prenom", "id"))).map(UtilisateurAdminDTO::new));
    }

    @GetMapping("/utilisateurs/AfficherTous")
    public ResponseEntity<List<UtilisateurAdminDTO>> listUtilisateurs() {
        List<UtilisateurAdminDTO> utilisateurs = utilisateurRepository.findAll().stream()
                .filter(utilisateur -> !estComptePatient(utilisateur))
                .map(UtilisateurAdminDTO::new)
                .toList();
        return new ResponseEntity<>(utilisateurs, HttpStatus.OK);
    }


    @PostMapping(path = "/utilisateurs/ajouter", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> ajouterUtilisateurs(
            @RequestParam("nom") String nom,
            @RequestParam("prenom") String prenom,
            @RequestParam("username") String username,
            @RequestParam("motDePasse") String motDePasse,
            @RequestParam("phone") String phone,
            @RequestParam("email") String email,
            @RequestParam("sexe") String sexe,
            @RequestParam("adresse") String adresse,
            @RequestParam("specialite") String specialite,
            @RequestParam(value = "numeroOrdre", required = false) String numeroOrdre,
            @RequestParam("roletypeId") RoleType roleType,
            @RequestParam(value = "photos", required = false) MultipartFile photos,
            @RequestParam("departementId") Long departementId,
            @RequestParam(value = "permissions", required = false) String permissionsJson) {

        if ("PATIENT".equals(roleType.getNom())) {
            return ResponseEntity.badRequest().body("Créez les comptes patient depuis le service Patients.");
        }

        // Vérifiez si l'email ou le nom d'utilisateur existe déjà
        if (utilisateurRepository.existsByEmail(email) || utilisateurRepository.existsByUsername(username)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body("Email ou nom d'utilisateur déjà utilisé.");
        }
        try {
            Set<String> permissions = permissionsJson == null ? Set.of() : lirePermissions(permissionsJson);
            // Créer un nouvel utilisateur
            Utilisateur nouvelUtilisateur = new Utilisateur();
            nouvelUtilisateur.setNom(nom);
            nouvelUtilisateur.setPrenom(prenom);
            nouvelUtilisateur.setUsername(username);
            nouvelUtilisateur.setEmail(email);
            nouvelUtilisateur.setPhone(phone);
            nouvelUtilisateur.setSexe(sexe);
            nouvelUtilisateur.setAdresse(adresse);
            nouvelUtilisateur.setSpecialite(specialite);
            nouvelUtilisateur.setNumeroOrdre(numeroOrdre == null || numeroOrdre.isBlank() ? null : numeroOrdre.trim());
            nouvelUtilisateur.setRoleType(roleType);
            if (acceptePermissions(roleType)) {
                nouvelUtilisateur.appliquerPermissions(permissions);
            }

            // Gérer le mot de passe
            if (motDePasse == null || motDePasse.isEmpty()) {
                return ResponseEntity.badRequest().body("Le mot de passe ne peut pas être vide.");
            }
            nouvelUtilisateur.setPassword(passwordEncoder.encode(motDePasse));

            // Gestion de l'image
            if (photos != null && !photos.isEmpty()) {
                FileInfo photoFileInfo = fileInfoService.creerFileInfo(photos);
                nouvelUtilisateur.setPhotos(photoFileInfo);
            }

            // Assigner le département
            Departement departement = departementRepository.findById(departementId)
                    .orElseThrow(() -> new RuntimeException("Département non trouvé avec l'ID : " + departementId));
            nouvelUtilisateur.setDepartement(departement);

            // Sauvegarder l'utilisateur
            utilisateurRepository.save(nouvelUtilisateur);

            // Envoyer un email de confirmation
            adminService.envoyerEmailConfirmation(nouvelUtilisateur);

            return ResponseEntity.status(HttpStatus.CREATED).body(new UtilisateurAdminDTO(nouvelUtilisateur));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Erreur lors de la création de l'utilisateur : " + e.getMessage());
        }
    }


    // Endpoint pour modifier un admin
    @PutMapping(path = "/utilisateurs/modifier/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> modifierUtilisateur(
            @PathVariable Long id,
            @AuthenticationPrincipal Utilisateur administrateur,
            @RequestParam("nom") String nom,
            @RequestParam("prenom") String prenom,
            @RequestParam("username") String username,
            @RequestParam(value = "motDePasse", required = false) String motDePasse,
            @RequestParam("phone") String phone,
            @RequestParam("email") String email,
            @RequestParam("sexe") String sexe,
            @RequestParam("adresse") String adresse,
            @RequestParam("specialite") String specialite,
            @RequestParam(value = "numeroOrdre", required = false) String numeroOrdre,
            @RequestParam("roletypeId") RoleType roleType,
            @RequestParam(value = "photos", required = false) MultipartFile photos,
            @RequestParam("departementId") Long departementId,
            @RequestParam(value = "permissions", required = false) String permissionsJson) {

        // Vérifiez si l'utilisateur existe
        Utilisateur utilisateur = utilisateurRepository.findById(id).orElse(null);
        if (utilisateur == null || estComptePatient(utilisateur)) {
            return ResponseEntity.notFound().build();
        }
        if ("PATIENT".equals(roleType.getNom())) {
            return ResponseEntity.badRequest().body("Le rôle Patient correspond au portail patient.");
        }
        if (id.equals(administrateur.getId()) && !"ADMIN".equals(roleType.getNom())) {
            return ResponseEntity.badRequest().body("Vous ne pouvez pas retirer votre propre rôle administrateur.");
        }

        // Vérifiez si l'email ou le nom d'utilisateur existe déjà (exclure l'utilisateur actuel)
        if (utilisateurRepository.existsByEmail(email) && !utilisateur.getEmail().equals(email)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body("Email déjà utilisé par un autre utilisateur.");
        }
        if (utilisateurRepository.existsByUsernameAndIdNot(username, id)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body("Nom d'utilisateur déjà utilisé par un autre utilisateur.");
        }

        try {
            Set<String> permissions = permissionsJson == null ? null : lirePermissions(permissionsJson);
            // Mettre à jour les propriétés de l'utilisateur
            utilisateur.setNom(nom);
            utilisateur.setPrenom(prenom);
            utilisateur.setUsername(username);
            utilisateur.setEmail(email);
            utilisateur.setPhone(phone);
            utilisateur.setSexe(sexe);
            utilisateur.setAdresse(adresse);
            utilisateur.setSpecialite(specialite);
            if (numeroOrdre != null) utilisateur.setNumeroOrdre(numeroOrdre.isBlank() ? null : numeroOrdre.trim());
            utilisateur.setRoleType(roleType);
            if (!acceptePermissions(roleType)) {
                utilisateur.appliquerPermissions(null);
            } else if (permissionsJson != null) {
                utilisateur.appliquerPermissions(permissions);
            }

            // Gestion du mot de passe
            if (motDePasse != null && !motDePasse.isEmpty()) {
                utilisateur.setPassword(passwordEncoder.encode(motDePasse));
            }

            // Gestion de l'image
            if (photos != null && !photos.isEmpty()) {
                FileInfo photoFileInfo = fileInfoService.creerFileInfo(photos);
                utilisateur.setPhotos(photoFileInfo);
            }

            // Assigner le département
            Departement departement = departementRepository.findById(departementId)
                    .orElseThrow(() -> new RuntimeException("Département non trouvé avec l'ID : " + departementId));
            utilisateur.setDepartement(departement);

            // Sauvegarder les modifications
            utilisateurRepository.save(utilisateur);

            return ResponseEntity.ok(new UtilisateurAdminDTO(utilisateur));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Erreur lors de la modification de l'utilisateur : " + e.getMessage());
        }
    }
    // Endpoint pour afficher un admin par ID
    @GetMapping("/utilisateurs/afficher/{id}")
    public ResponseEntity<?> afficherAdmin(@PathVariable Long id) {
        Optional<Utilisateur> adminOptional = utilisateurRepository.findById(id)
                .filter(utilisateur -> !estComptePatient(utilisateur));

        if (adminOptional.isPresent()) {
            return ResponseEntity.ok(new UtilisateurAdminDTO(adminOptional.get()));
        } else {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body("Admin non trouvé avec l'id : " + id);
        }
    }

    private boolean acceptePermissions(RoleType roleType) {
        return !"ADMIN".equals(roleType.getNom()) && !"PATIENT".equals(roleType.getNom());
    }

    private boolean estComptePatient(Utilisateur utilisateur) {
        return utilisateur instanceof Patient
                || utilisateur.getRoleType() != null && "PATIENT".equals(utilisateur.getRoleType().getNom());
    }

    private Set<String> lirePermissions(String permissionsJson) {
        JsonNode contenu;
        try {
            contenu = objectMapper.readTree(permissionsJson);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Le champ permissions doit être un tableau JSON de codes.");
        }
        if (contenu != null && contenu.isNull()) {
            return null;
        }
        if (contenu == null || !contenu.isArray()) {
            throw new IllegalArgumentException("Le champ permissions doit être un tableau JSON de codes.");
        }

        Set<String> permissions = new HashSet<>();
        for (JsonNode entree : contenu) {
            if (!entree.isTextual()) {
                throw new IllegalArgumentException("Chaque permission doit être un code du catalogue.");
            }
            Permission permission = Permission.fromCode(entree.textValue())
                    .orElseThrow(() -> new IllegalArgumentException("Permission inconnue."));
            permissions.add(permission.code());
        }
        return permissions;
    }

    // Endpoint pour supprimer un admin
    @DeleteMapping("/utilisateurs/supprimer/{id}")
    public ResponseEntity<String> supprimerAdmin(@PathVariable Long id,
                                                @AuthenticationPrincipal Utilisateur administrateur) {
        if (id.equals(administrateur.getId())) {
            return ResponseEntity.badRequest().body("Vous ne pouvez pas supprimer votre propre compte.");
        }
        if (utilisateurRepository.findById(id).filter(utilisateur -> !estComptePatient(utilisateur)).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        String message = adminService.supprimerUtilisateur(id);
        return ResponseEntity.ok(message);
    }



    // Endpoint pour ajouter Un Patient

    @PostMapping(path = "/ajouter/Patient", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)

    public ResponseEntity<?> AjouterPatient(
            @RequestParam("nom") String nom,
            @RequestParam("prenom") String prenom,
            @RequestParam("username") String username,
            @RequestParam("motDePasse") String motDePasse,
            @RequestParam("phone") String phone,
            @RequestParam("email") String email,
            @RequestParam("sexe") String sexe,
            @RequestParam("adresse") String adresse,
            @ModelAttribute IdentiteClinique identite,
            @RequestParam("poids") String poids,
            @RequestParam(value = "photos", required = false) MultipartFile photos,
            @RequestParam("ethenie") String ethenie) {

        // Vérifiez si l'email ou le nom d'utilisateur existe déjà
        if (utilisateurRepository.existsByEmail(email) || utilisateurRepository.existsByUsername(username)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body("Email ou nom d'utilisateur déjà utilisé.");
        }
        try {
            // Créer un nouvel utilisateur
            Patient nouvelUtilisateur = new Patient();
            nouvelUtilisateur.setNom(nom);
            nouvelUtilisateur.setPrenom(prenom);
            nouvelUtilisateur.setUsername(username);
            nouvelUtilisateur.setEmail(email);
            nouvelUtilisateur.setPhone(phone);
            nouvelUtilisateur.setSexe(sexe);
            nouvelUtilisateur.setAdresse(adresse);
            identite.appliquer(nouvelUtilisateur);
            dossiersPatients.attribuerNumero(nouvelUtilisateur);
            nouvelUtilisateur.setPoids(poids);
            // Gérer le mot de passe
            if (motDePasse == null || motDePasse.isEmpty()) {
                return ResponseEntity.badRequest().body("Le mot de passe ne peut pas être vide.");
            }
            nouvelUtilisateur.setPassword(passwordEncoder.encode(motDePasse));

            // Gestion de l'image
            if (photos != null && !photos.isEmpty()) {
                FileInfo photoFileInfo = fileInfoService.creerFileInfo(photos);
                nouvelUtilisateur.setPhotos(photoFileInfo);
            }

            nouvelUtilisateur.setEthenie(ethenie);
            nouvelUtilisateur.setStatus(StatusCompte.ACTIVE);
            // Assigner le rôle "PATIENT"
            RoleType patientRole = roleRepository.findByNom("PATIENT")
                    .orElseGet(() -> roleRepository.save(new RoleType("PATIENT")));
            if (patientRole == null) {
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Erreur : le rôle 'PATIENT' n'a pas pu être assigné.");
            }
            nouvelUtilisateur.setRoleType(patientRole);

            // Sauvegarder l'utilisateur
            utilisateurRepository.save(nouvelUtilisateur);

            // Envoyer un email de confirmation
            adminService.envoyerEmailConfirmation(nouvelUtilisateur);

            return ResponseEntity.status(HttpStatus.CREATED).body(nouvelUtilisateur);
        } catch (org.springframework.web.server.ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Erreur lors de la création de l'utilisateur : " + e.getMessage());
        }
    }


    @PutMapping(path = "/modifier/Patient/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> modifierPatient(
            @PathVariable Long id,
            @RequestParam("nom") String nom,
            @RequestParam("prenom") String prenom,
            @RequestParam("username") String username,
            @RequestParam(value = "motDePasse", required = false) String motDePasse,
            @RequestParam("phone") String phone,
            @RequestParam("email") String email,
            @RequestParam("sexe") String sexe,
            @RequestParam("adresse") String adresse,
            @ModelAttribute IdentiteClinique identite,
            @RequestParam("poids") String poids,
            @RequestParam(value = "photos", required = false) MultipartFile photos,
            @RequestParam("ethenie") String ethenie) {

        // Créer un objet Patient pour mettre à jour
        Patient patientModifie = new Patient();
        patientModifie.setNom(nom);
        patientModifie.setPrenom(prenom);
        patientModifie.setUsername(username);
        patientModifie.setEmail(email);
        patientModifie.setPhone(phone);
        patientModifie.setSexe(sexe);
        patientModifie.setAdresse(adresse);
        identite.appliquer(patientModifie);
        patientModifie.setPoids(poids);
        patientModifie.setEthenie(ethenie);

        // Mettre à jour le mot de passe si fourni
        if (motDePasse != null && !motDePasse.isEmpty()) {
            patientModifie.setPassword(motDePasse);
        }

        // Gérer l'image si fournie
        if (photos != null && !photos.isEmpty()) {
            FileInfo photoFileInfo = fileInfoService.creerFileInfo(photos);
            patientModifie.setPhotos(photoFileInfo);
        }

        try {
            Patient patientResultat = adminService.modifierPatient(id, patientModifie);
            return ResponseEntity.ok(patientResultat);
        } catch (AccessDeniedException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Erreur lors de la modification du patient : " + e.getMessage());
        }
    }






}








