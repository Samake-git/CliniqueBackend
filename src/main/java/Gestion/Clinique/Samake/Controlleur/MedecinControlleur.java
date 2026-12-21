package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.Dossier.DossierPatientService;
import Gestion.Clinique.Samake.Dossier.IdentiteClinique;
import org.springframework.data.domain.Sort;
import Gestion.Clinique.Samake.DTO.PageResultat;
import Gestion.Clinique.Samake.config.Acces;
import Gestion.Clinique.Samake.config.ModuleRequis;
import Gestion.Clinique.Samake.Model.ModuleStructure;

import Gestion.Clinique.Samake.DTO.ConsultationRequest;
import Gestion.Clinique.Samake.Model.*;
import Gestion.Clinique.Samake.Repository.RoleRepository;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import Gestion.Clinique.Samake.Service.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/api/medecin")
public class MedecinControlleur {
    @Autowired
    private AccesPortailPatient accesPortail;
    @Autowired
    private Gestion.Clinique.Samake.Journal.JournalService journal;
    @Autowired
    private Gestion.Clinique.Samake.Auth.MotDePasseOublieService demandesMotDePasse;
    @Autowired
    private Gestion.Clinique.Samake.Repository.TicketRepository ticketsIdentification;



    @Autowired
    private AnalyseService analyseService;

    @Autowired
    private TicketService ticketService;

    @Autowired
    private RendezVousService rendezVousService;

    @Autowired
    private PrescriptionDetailService prescriptionDetailService;

    @Autowired
    private UtilisateurRepository utilisateurRepository;
    @Autowired
    private Gestion.Clinique.Samake.Repository.PatientRepository patientsDoublons;

    @Autowired
    private FileInfoService fileInfoService;

    @Autowired
    FilesStorageService storageService;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private MotifConsultationService motifConsultationService;

    @Autowired
    private ConsultationService consultationService;

    @Autowired
    private PrescriptionService prescriptionService;

    @Autowired
    private AdminService adminService;
    @Autowired
    private DossierPatientService dossiersPatients;

    @Autowired
    private EmploiDuTempsService emploiDuTempsService;
    @Autowired
    private Gestion.Clinique.Samake.Repository.AnalyseRepository analyseRepository;
    @Autowired
    private Gestion.Clinique.Samake.Repository.PrescriptionRepository prescriptionRepository;
    @Autowired
    private Gestion.Clinique.Samake.Repository.ConsultationRepository consultationRepository;



    @Acces(Acces.Perimetre.ABONNEMENT_ACTIF)
    @GetMapping("/patients/page")
    public Gestion.Clinique.Samake.DTO.PageResultat<Utilisateur> pagePatients(@RequestParam(defaultValue = "") String q,
                                                                         @RequestParam(defaultValue = "0") int page,
                                                                         @RequestParam(defaultValue = "25") int taille) {
        return Gestion.Clinique.Samake.DTO.PageResultat.de(utilisateurRepository.rechercherPatients(
            Gestion.Clinique.Samake.DTO.PageResultat.motif(q),
            Gestion.Clinique.Samake.DTO.PageResultat.demande(page, taille, org.springframework.data.domain.Sort.by("id").descending())));
    }

    @Acces(Acces.Perimetre.ABONNEMENT_ACTIF)
    @GetMapping("/patients/afficherTous")
      public ResponseEntity<List<Utilisateur>> getAllPatientUsers() {
        List<Utilisateur> patients = adminService.listUtilisateursPatient();
        return ResponseEntity.ok(patients);
    }


    /** Refus métier (ticket déjà pris, consultation existante…) : message lisible dans « detail ». */
    @org.springframework.web.bind.annotation.ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public org.springframework.http.ProblemDetail refus(org.springframework.web.server.ResponseStatusException e) { return e.getBody(); }

    // Cycle du ticket côté médecin : prise en charge (un seul médecin), remise dans la file, clôture.
    // Les refus (déjà pris, consultation commencée…) arrivent en 409 avec un message lisible.
    @ModuleRequis(ModuleStructure.ACCUEIL)
    @PutMapping("/ticket/prise-en-charge/{id}")
    public Ticket prendreEnChargeTicket(@PathVariable Long id) throws Exception {
        return ticketService.prendreEnChargeTicket(id);
    }

    @ModuleRequis(ModuleStructure.ACCUEIL)
    @PutMapping("/ticket/liberer/{id}")
    public Ticket libererTicket(@PathVariable Long id) throws Exception {
        return ticketService.libererTicket(id);
    }

    @ModuleRequis(ModuleStructure.ACCUEIL)
    @PutMapping("/ticket/suivant")
    public Ticket ticketSuivant() throws Exception {
        return ticketService.prendreSuivant();
    }

    @ModuleRequis(ModuleStructure.ACCUEIL)
    @PutMapping("/ticket/traiter/{id}")
    public Ticket traiterTicket(@PathVariable Long id) throws Exception {
        return ticketService.traiterTicket(id);
    }


    // Récupérer tous les motifs de consultation
    @ModuleRequis(ModuleStructure.ACCUEIL)
    @GetMapping(path = "/MotifConsultation/afficherTous")
    public List<MotifConsultation> getAllMotifs() {
        return motifConsultationService.getAllMotifs();
    }

    // Récupérer un motif de consultation par ID
    @ModuleRequis(ModuleStructure.ACCUEIL)
    @GetMapping("/MotifConsultation/afficherPar/{id}")
    public ResponseEntity<MotifConsultation> getMotifById(@PathVariable int id) {
        try {
            MotifConsultation motif = motifConsultationService.getMotifById(id);
            return new ResponseEntity<>(motif, HttpStatus.OK);
        } catch (Exception e) {
            return new ResponseEntity<>(HttpStatus.NOT_FOUND);
        }
    }

    // Créer un nouveau motif de consultation
    @ModuleRequis(ModuleStructure.ACCUEIL)
    @PostMapping(path = "/motifconsultation/Creer")
    public ResponseEntity<MotifConsultation> createMotif(@RequestBody MotifConsultation motif) {
        try {
            MotifConsultation createdMotif = motifConsultationService.ajouterMotifConsultation(motif);
            return new ResponseEntity<>(createdMotif, HttpStatus.CREATED);
        } catch (org.springframework.web.server.ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            return new ResponseEntity<>(HttpStatus.BAD_REQUEST);
        }
    }

    // Modifier un motif de consultation
    @ModuleRequis(ModuleStructure.ACCUEIL)
    @PutMapping("/motifconsultation/modifier/{id}")
    public ResponseEntity<MotifConsultation> updateMotif(@PathVariable int id, @RequestBody MotifConsultation motifDetails) {
        try {
            MotifConsultation updatedMotif = motifConsultationService.modifierMotifConsultation(id, motifDetails);
            return new ResponseEntity<>(updatedMotif, HttpStatus.OK);
        } catch (org.springframework.web.server.ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            return new ResponseEntity<>(HttpStatus.NOT_FOUND);
        }
    }

    // Supprimer un motif de consultation
    @ModuleRequis(ModuleStructure.ACCUEIL)
    @DeleteMapping("/motifconsultation/supprimer/{id}")
    public ResponseEntity<Void> deleteMotif(@PathVariable int id) {
        try {
            motifConsultationService.deleteMotif(id);
            return new ResponseEntity<>(HttpStatus.NO_CONTENT);  // Retourne un statut 204 (No Content) en cas de succès
        } catch (org.springframework.web.server.ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            return new ResponseEntity<>(HttpStatus.NOT_FOUND);  // Retourne un statut 404 si le motif n'est pas trouvé
        }
    }


    // Ajouter une consultation
    @ModuleRequis(ModuleStructure.CONSULTATIONS)
    @PostMapping("/Consultation/ajouter")
    public ResponseEntity<Consultation> addConsultation(@RequestBody ConsultationRequest request) throws Exception {
        Long patientId = request.getPatient() == null ? null : request.getPatient().getId();

        // Ajouter la consultation avec les valeurs fournies dans la requête
        Consultation consultation = consultationService.ajouterConsultation(
                patientId,
                request.getTicketId(),
                request.getDescription(),
                request.getNote()
        );

        return ResponseEntity.status(201).body(consultation);
    }


    // Modifier une consultation
    @ModuleRequis(ModuleStructure.CONSULTATIONS)
    @PutMapping("/Consultation/modifier/{id}")
    public ResponseEntity<?> modifierConsultation(@PathVariable int id, @RequestBody Consultation updatedConsultation) {
        try {
            Consultation consultationModifiee = consultationService.modifierConsultation(id, updatedConsultation);
            return ResponseEntity.ok(consultationModifiee);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // Supprimer une consultation
    @ModuleRequis(ModuleStructure.CONSULTATIONS)
    @DeleteMapping("/Consultation/supprimer/{id}")
    public ResponseEntity<?> supprimerConsultation(@PathVariable int id) {
        try {
            consultationService.supprimerConsultation(id);
            return ResponseEntity.ok("Consultation supprimée avec succès.");
        } catch (Exception e) {
            return ResponseEntity.status(404).body(e.getMessage());
        }
    }

    @ModuleRequis(ModuleStructure.CONSULTATIONS)
    @GetMapping("/Consultation/page")
    public PageResultat<Consultation> pageConsultation(@RequestParam(defaultValue = "") String q,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "25") int taille) {
        return PageResultat.de(consultationRepository.rechercher(PageResultat.motif(q), PageResultat.demande(page, taille, Sort.by(Sort.Direction.DESC, "id"))));
    }

    // Afficher toutes les consultations
    @ModuleRequis(ModuleStructure.CONSULTATIONS)
    @GetMapping("/Consultation/affichertous")
    public ResponseEntity<List<Consultation>> getAllConsultations() {
        List<Consultation> consultations = consultationService.getAllConsultations();
        return ResponseEntity.ok(consultations);
    }

    // Afficher une consultation par ID
    @ModuleRequis(ModuleStructure.CONSULTATIONS)
    @GetMapping("/Consultation/afficher/{id}")
    public ResponseEntity<?> getConsultationById(@PathVariable int id) {
        try {
            Consultation consultation = consultationService.getConsultationById(id);
            return ResponseEntity.ok(consultation);
        } catch (Exception e) {
            return ResponseEntity.status(404).body(e.getMessage());
        }
    }




    // Créer une nouvelle prescription
    @ModuleRequis(ModuleStructure.CONSULTATIONS)
    @PostMapping(path = "/prescriptions/ajouter")
    public ResponseEntity<?> createPrescription(@RequestBody Prescription prescription) {
        try {
            Prescription createdPrescription = prescriptionService.createPrescription(prescription);
            return ResponseEntity.ok(createdPrescription);
        } catch (IllegalArgumentException e) {
            // Si le patient n'existe pas, renvoyer un message clair
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(e.getMessage());
        } catch (Exception e) {
            // Pour toute autre exception, renvoyer un message générique
            return ResponseEntity.badRequest().body("Erreur lors de la création de la prescription.");
        }
    }


    @ModuleRequis(ModuleStructure.CONSULTATIONS)
    @GetMapping("/prescriptions/page")
    public PageResultat<Prescription> pagePrescription(@RequestParam(defaultValue = "") String q,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "25") int taille) {
        return PageResultat.de(prescriptionRepository.rechercher(PageResultat.motif(q), PageResultat.demande(page, taille, Sort.by(Sort.Direction.DESC, "id"))));
    }

    // Récupérer toutes les prescriptions
    @ModuleRequis(ModuleStructure.CONSULTATIONS)
    @GetMapping("/prescriptions/afficherTous")
    public ResponseEntity<List<Prescription>> getAllPrescriptions() {
        return ResponseEntity.ok(prescriptionService.getAllPrescriptions());
    }

    // Récupérer une prescription par ID
    @ModuleRequis(ModuleStructure.CONSULTATIONS)
    @GetMapping("/prescriptions/afficher/{id}")
    public ResponseEntity<Prescription> getPrescriptionById(@PathVariable Integer id) {
        return prescriptionService.getPrescriptionById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    // Mettre à jour une prescription
    @ModuleRequis(ModuleStructure.CONSULTATIONS)
    @PutMapping("/prescriptions/modifier/{id}")
    public ResponseEntity<Prescription> updatePrescription(@PathVariable Integer id, @RequestBody Prescription updatedPrescription) {
        try {
            Prescription prescription = prescriptionService.updatePrescription(id, updatedPrescription);
            return ResponseEntity.ok(prescription);
        } catch (RuntimeException e) {
            return ResponseEntity.notFound().build();
        }
    }



    // Supprimer une prescription par ID
    @ModuleRequis(ModuleStructure.CONSULTATIONS)
    @DeleteMapping("/prescriptions/supprimer/{id}")
    public ResponseEntity<Void> deletePrescription(@PathVariable int id) {
        try {
            prescriptionService.deletePrescription(id);
            return ResponseEntity.noContent().build();
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        }
    }

    @ModuleRequis(ModuleStructure.CONSULTATIONS)
    @GetMapping("/prescriptionDetail/prescription/{prescriptionId}")
    public ResponseEntity<List<PrescriptionDetail>> getPrescriptionDetailsByPrescriptionId(@PathVariable Integer prescriptionId) {
        List<PrescriptionDetail> details = prescriptionDetailService.getPrescriptionDetailsByPrescriptionId(prescriptionId);
        return ResponseEntity.ok(details);
    }


    // Créer un nouveau détail de prescription
    @ModuleRequis(ModuleStructure.CONSULTATIONS)
    @PostMapping(path = "/prescriptionDetail/ajouter")
    public ResponseEntity<PrescriptionDetail> createPrescriptionDetail(@RequestBody PrescriptionDetail prescriptionDetail,
                                                                       @RequestParam(required = false) Integer prescriptionId) {
        try {
            // La référence vers l'ordonnance n'est pas lue dans le corps (@JsonBackReference) : elle passe en paramètre.
            if (prescriptionId != null) {
                Prescription ordonnance = new Prescription();
                ordonnance.setId(prescriptionId);
                prescriptionDetail.setPrescription(ordonnance);
            }
            PrescriptionDetail createdDetail = prescriptionDetailService.createPrescriptionDetail(prescriptionDetail);
            return ResponseEntity.ok(createdDetail);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(null); // Pour des erreurs spécifiques
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(null);
        }
    }


    // Récupérer tous les détails de prescription
    @ModuleRequis(ModuleStructure.CONSULTATIONS)
    @GetMapping(path = "/prescriptionDetail/afficherTous")
    public ResponseEntity<List<PrescriptionDetail>> getAllPrescriptionDetails() {
        List<PrescriptionDetail> details = prescriptionDetailService.getAllPrescriptionDetails();
        return ResponseEntity.ok(details);
    }



    // Mettre à jour un détail de prescription
    @ModuleRequis(ModuleStructure.CONSULTATIONS)
    @PutMapping("/prescriptionDetail/modifier/{id}")
    public ResponseEntity<PrescriptionDetail> updatePrescriptionDetail(@PathVariable Integer id, @RequestBody PrescriptionDetail updatedDetail) {
        try {
            PrescriptionDetail detail = prescriptionDetailService.updatePrescriptionDetail(id, updatedDetail);
            return ResponseEntity.ok(detail);
        } catch (RuntimeException e) {
            return ResponseEntity.notFound().build();
        }
    }

    // Supprimer un détail de prescription
    @ModuleRequis(ModuleStructure.CONSULTATIONS)
    @DeleteMapping("/prescriptionDetail/supprimer/{id}")
    public ResponseEntity<Void> deletePrescriptionDetail(@PathVariable Integer id) {
        prescriptionDetailService.deletePrescriptionDetail(id);
        return ResponseEntity.ok().build();
    }




    // Endpoint pour créer une nouvelle analyse
    @ModuleRequis(ModuleStructure.LABORATOIRE)
    @PostMapping("/analyses/ajouter")
    public ResponseEntity<Analyse> createAnalyse(@RequestBody Analyse analyse) throws Exception {
        Analyse createdAnalyse = analyseService.createAnalyse(analyse);
        return ResponseEntity.ok(createdAnalyse);
    }

    @ModuleRequis(ModuleStructure.LABORATOIRE)
    @GetMapping("/analyses/page")
    public PageResultat<Analyse> pageAnalyse(@RequestParam(defaultValue = "") String q,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "25") int taille,
                                             @AuthenticationPrincipal Utilisateur lecteur) {
        return PageResultat.de(analyseRepository.rechercher(PageResultat.motif(q), LaboratoireService.prescripteurSeul(lecteur),
                PageResultat.demande(page, taille, Sort.by(Sort.Direction.DESC, "id"))));
    }

    // Endpoint pour récupérer toutes les analyses
    @ModuleRequis(ModuleStructure.LABORATOIRE)
    @GetMapping("/analyses/afficherTous")
    public ResponseEntity<List<Analyse>> getAllAnalyses(@AuthenticationPrincipal Utilisateur lecteur) {
        List<Analyse> analyses = analyseService.getAllAnalyses(lecteur);
        return ResponseEntity.ok(analyses);
    }

    // Endpoint pour récupérer une analyse par ID
    @ModuleRequis(ModuleStructure.LABORATOIRE)
    @GetMapping("/analyses/afficher/{id}")
    public ResponseEntity<Analyse> getAnalyseById(@PathVariable int id, @AuthenticationPrincipal Utilisateur lecteur) {
        Optional<Analyse> analyse = analyseService.getAnalyseById(id, lecteur);
        return analyse.map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }


    // Endpoint pour mettre à jour une analyse
    @ModuleRequis(ModuleStructure.LABORATOIRE)
    @PutMapping("/analyses/modifier/{id}")
    public ResponseEntity<Analyse> updateAnalyse(@PathVariable int id, @RequestBody Analyse updatedAnalyse,
                                                 @AuthenticationPrincipal Utilisateur auteur) {
        return ResponseEntity.ok(analyseService.updateAnalyse(id, updatedAnalyse, auteur));
    }


    // Endpoint pour supprimer une analyse par ID
    @ModuleRequis(ModuleStructure.LABORATOIRE)
    @DeleteMapping("/analyses/supprimer/{id}")
    public ResponseEntity<Void> deleteAnalyse(@PathVariable int id, @AuthenticationPrincipal Utilisateur auteur) {
        analyseService.deleteAnalyse(id, auteur);
        return ResponseEntity.noContent().build();
    }

    // Endpoint pour emplois du temps

    @ModuleRequis(ModuleStructure.RENDEZ_VOUS)
    @PostMapping("/EmploisDuTemps/ajouter")
    public EmploiDuTemps ajouterDisponibilite(@RequestBody EmploiDuTemps emploiDuTemps) throws Exception {

        if (emploiDuTemps.getJour().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Le jour ne peut pas être dans le passé");
        }

        if (!emploiDuTemps.isValidDisponibility()) {
            throw new IllegalArgumentException("L'heure de début doit être avant l'heure de fin");
        }

        return emploiDuTempsService.ajouterDisponibilite(emploiDuTemps);
    }

    @ModuleRequis(ModuleStructure.RENDEZ_VOUS)
    @PutMapping("/EmploisDuTemps/modifier/{id}")
    public EmploiDuTemps modifierDisponibilite(@PathVariable Long id, @RequestBody EmploiDuTemps emploiDuTempsDetails) {
        return emploiDuTempsService.modifierDisponibilite(id, emploiDuTempsDetails);
    }

    @ModuleRequis(ModuleStructure.RENDEZ_VOUS)
    @DeleteMapping("/EmploisDuTemps/supprimer/{id}")
    public void supprimerDisponibilite(@PathVariable Long id) {
        emploiDuTempsService.supprimerDisponibilite(id);
    }

    @ModuleRequis(ModuleStructure.RENDEZ_VOUS)
    @GetMapping("/EmploisDuTemps/afficher")
    public List<EmploiDuTemps> afficherDisponibilites() {
        return emploiDuTempsService.afficherDisponibilites();
    }

    @ModuleRequis(ModuleStructure.RENDEZ_VOUS)
    @GetMapping("/EmploisDuTemps/afficher/jour")
    public List<EmploiDuTemps> afficherDisponibilitesParJour(@RequestParam LocalDate jour) {
        return emploiDuTempsService.afficherDisponibilitesParJour(jour);
    }

    @ModuleRequis(ModuleStructure.RENDEZ_VOUS)
    @GetMapping("/EmploisDuTemps/mes-disponibilites")
    public List<EmploiDuTemps> getMesDisponibilites() throws Exception {
        return emploiDuTempsService.afficherDisponibilitesParCreateur();
    }

    // Reservez une heures de disponibilite
    @ModuleRequis(ModuleStructure.RENDEZ_VOUS)
    @PostMapping("/EmploisDuTemps/reserver/{id}")
    public EmploiDuTemps reserverCreneau(@PathVariable Long id, @RequestParam String rendezVous) {
        return emploiDuTempsService.reserverCreneau(id, rendezVous);
    }
    // LIberer une heures de disponibilite
    @ModuleRequis(ModuleStructure.RENDEZ_VOUS)
    @PostMapping("/EmploisDuTemps/liberer/{id}")
    public EmploiDuTemps libererCreneau(@PathVariable Long id) {
        return emploiDuTempsService.libererCreneau(id);
    }



    @ModuleRequis(ModuleStructure.RENDEZ_VOUS)
    @DeleteMapping("/rendezvous/annuler/{id}")
    public ResponseEntity<Void> annulerRendezVous(@PathVariable Long id) {
        try {
            rendezVousService.annulerRendezVous(id);
            return ResponseEntity.noContent().build();
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
        }
    }

    @ModuleRequis(ModuleStructure.RENDEZ_VOUS)
    @PutMapping("/rendezvous/valider/{id}")
    public ResponseEntity<RendezVous> validerRendezVous(@PathVariable Long id) {
        try {
            RendezVous rendezVous = rendezVousService.validerRendezVous(id);
            return ResponseEntity.ok(rendezVous);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
        }
    }

    @ModuleRequis(ModuleStructure.RENDEZ_VOUS)
    @GetMapping(path = "/rendezvous/afficherTous")
    public ResponseEntity<List<RendezVous>> obtenirTousRendezVous() {
        List<RendezVous> rendezVousList = rendezVousService.obtenirTousRendezVous();
        return ResponseEntity.ok(rendezVousList);
    }

    @ModuleRequis(ModuleStructure.RENDEZ_VOUS)
    @GetMapping("/rendezvous/emploiDuTemps/{emploiDuTempsId}")
    public ResponseEntity<List<RendezVous>> obtenirRendezVousParEmploiDuTemps(@PathVariable Long emploiDuTempsId) {
        try {
            List<RendezVous> rendezVous = rendezVousService.obtenirRendezVousParEmploiDuTemps(emploiDuTempsId);
            return ResponseEntity.ok(rendezVous);
        } catch (Exception e) {
            return ResponseEntity.status(404).body(null); // ou un autre code d'erreur approprié
        }
    }


    // Endpoint pour ajouter Un Patient

    @PostMapping(path = "/patients/ajouter", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)

    @Acces(Acces.Perimetre.ABONNEMENT_ACTIF)
    public ResponseEntity<?> AjouterPatient(
            @RequestParam("nom") String nom,
            @RequestParam("prenom") String prenom,
            @RequestParam(value = "username", required = false) String username,
            @RequestParam(value = "motDePasse", required = false) String motDePasse,
            @RequestParam("phone") String phone,
            @RequestParam(value = "email", required = false) String email,
            @RequestParam("sexe") String sexe,
            @RequestParam("adresse") String adresse,
            @ModelAttribute IdentiteClinique identite,
            @RequestParam(value = "poids", required = false) String poids,
            @RequestParam(value = "photos", required = false) MultipartFile photos,
            @RequestParam(value = "ethenie", required = false) String ethenie,
            @RequestParam(value = "confirmerDoublon", required = false, defaultValue = "false") boolean confirmerDoublon) {
        // Même nom, même prénom et même téléphone ou même date de naissance : sans doute une fiche qui existe déjà.
        if (!confirmerDoublon) {
            String chiffres = phone == null ? "" : phone.replaceAll("\\D", "");
            String tel = chiffres.length() > 8 ? chiffres.substring(chiffres.length() - 8) : chiffres;
            var existant = patientsDoublons.memeNomPrenom(nom, prenom).stream().filter(p -> {
                String autre = p.getPhone() == null ? "" : p.getPhone().replaceAll("\\D", "");
                autre = autre.length() > 8 ? autre.substring(autre.length() - 8) : autre;
                return (!tel.isEmpty() && tel.equals(autre))
                        || (identite.dateNaissance() != null && identite.dateNaissance().equals(p.getDateNaissance()));
            }).findFirst();
            if (existant.isPresent())
                return ResponseEntity.status(HttpStatus.CONFLICT).body("DOUBLON|Ce patient semble déjà enregistré : " + existant.get().getPrenom() + " "
                        + existant.get().getNom() + (existant.get().getNumeroDossier() != null ? " (dossier " + existant.get().getNumeroDossier() + ")" : "")
                        + ". Ouvrez sa fiche, ou confirmez s'il s'agit bien d'une autre personne.");
        }
        // L'e-mail est facultatif (beaucoup de patients n'en ont pas) ; l'identifiant par défaut est le téléphone.
        email = email == null || email.isBlank() ? null : email.trim();
        username = username == null || username.isBlank() ? null : username.trim();
        if (email != null && utilisateurRepository.existsByEmail(email)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body("Cet e-mail est déjà utilisé par un autre compte.");
        }
        if (username != null && utilisateurRepository.existsByUsername(username)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body("Cet identifiant est déjà utilisé.");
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
            // Identifiant (téléphone) et mot de passe provisoire générés, imprimés sur la fiche d'accès du patient.
            var acces = accesPortail.ouvrir(nouvelUtilisateur);
            if (motDePasse != null && !motDePasse.isBlank()) {
                if (motDePasse.length() < 7) return ResponseEntity.badRequest().body("Le mot de passe doit faire au moins 7 caractères.");
                nouvelUtilisateur.setPassword(passwordEncoder.encode(motDePasse));
                acces = new AccesPortailPatient.Acces(acces.identifiant(), motDePasse);
            }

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

            journal.tracer(Gestion.Clinique.Samake.Journal.JournalService.PATIENT, nouvelUtilisateur.getId(), "CREATION", "Fiche créée");
            // Envoyer un email de confirmation (seulement à une vraie adresse)
            if (!AccesPortailPatient.emailTechnique(nouvelUtilisateur.getEmail())) adminService.envoyerEmailConfirmation(nouvelUtilisateur);

            nouvelUtilisateur.setAccesPortail(acces);
            return ResponseEntity.status(HttpStatus.CREATED).body(nouvelUtilisateur);
        } catch (org.springframework.web.server.ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Erreur lors de la création de l'utilisateur : " + e.getMessage());
        }
    }


    @Acces(Acces.Perimetre.ABONNEMENT_ACTIF)
    @PutMapping(path = "/patients/modifier/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> modifierPatient(
            @PathVariable Long id,
            @RequestParam("nom") String nom,
            @RequestParam("prenom") String prenom,
            @RequestParam(value = "username", required = false) String username,
            @RequestParam(value = "motDePasse", required = false) String motDePasse,
            @RequestParam("phone") String phone,
            @RequestParam(value = "email", required = false) String email,
            @RequestParam("sexe") String sexe,
            @RequestParam("adresse") String adresse,
            @ModelAttribute IdentiteClinique identite,
            @RequestParam(value = "poids", required = false) String poids,
            @RequestParam(value = "photos", required = false) MultipartFile photos,
            @RequestParam(value = "ethenie", required = false) String ethenie) {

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



    /** Fiche d'identification (icône « ? ») : lue par l'accueil, la caisse, les soignants, sans ouvrir le dossier médical. */
    @Acces(Acces.Perimetre.ABONNEMENT_ACTIF)
    @GetMapping("/patients/{id}/identification")
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public ResponseEntity<?> identification(@PathVariable Long id) {
        var utilisateur = utilisateurRepository.findById(id).orElse(null);
        if (!(utilisateur instanceof Patient p)) return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Patient introuvable.");
        var resume = Gestion.Clinique.Samake.DTO.PatientAccueil.de(p, p.getPhone());
        var visite = ticketsIdentification.findFirstByPatient_IdOrderByDateCreationDesc(id).orElse(null);
        return ResponseEntity.ok(new Gestion.Clinique.Samake.DTO.IdentificationPatient(p.getId(), p.getNumeroDossier(), p.getNom(),
                p.getPrenom(), p.getSexe(), resume.age(), resume.ageEstime(), resume.dateNaissance(), p.getPhone(), p.getAdresse(),
                p.getProfession(), p.getContactUrgenceNom(), p.getContactUrgenceTelephone(), p.getContactUrgenceLien(),
                p.getGroupeSanguin(), visite == null ? null : visite.getDateCreation(),
                visite == null || visite.getMotifConsultation() == null ? null : visite.getMotifConsultation().getNom(),
                p.getPhotos() != null));
    }

    /** Nouveau mot de passe provisoire (patient qui l'a oublié, ou fiche d'accès perdue), à changer à la connexion. */
    @Acces(Acces.Perimetre.ABONNEMENT_ACTIF)
    @PostMapping("/patients/{id}/acces-portail")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<?> accesPortail(@PathVariable Long id) {
        var utilisateur = utilisateurRepository.findById(id).orElse(null);
        if (!(utilisateur instanceof Patient patient)) return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Patient introuvable.");
        var acces = accesPortail.ouvrir(patient);
        utilisateurRepository.save(patient);
        journal.tracer(Gestion.Clinique.Samake.Journal.JournalService.PATIENT, patient.getId(), "MOT_DE_PASSE", "Nouveau mot de passe provisoire du portail remis au patient");
        demandesMotDePasse.cloreDemandes(patient.getId(), "Mot de passe provisoire remis à l'accueil");
        return ResponseEntity.ok(acces);
    }

    @Acces(Acces.Perimetre.ABONNEMENT_ACTIF)
    @DeleteMapping("/patients/supprimer/{id}")
    public String supprimerPatient(@PathVariable("id") Long id) {
        return adminService.supprimerPatient(id); // Appelle le service pour supprimer le patient
    }





}
