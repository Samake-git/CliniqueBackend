package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.config.Acces;
import Gestion.Clinique.Samake.config.ModuleRequis;
import Gestion.Clinique.Samake.Model.ModuleStructure;

import Gestion.Clinique.Samake.DTO.DemandeRendezVousRequest;
import Gestion.Clinique.Samake.DTO.RendezVousModifierDTO;
import Gestion.Clinique.Samake.DTO.RendezVousPatient;
import Gestion.Clinique.Samake.Model.*;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import Gestion.Clinique.Samake.Service.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;


@RestController
@RequestMapping("/api/patient")
public class PatientControlleur {

    @Autowired
    private ConsultationService consultationService;

    @Autowired
    private AnalyseService analyseService;

    @Autowired
    private Gestion.Clinique.Samake.Agenda.AgendaService agenda;

    @Autowired
    private ResultatExamenService resultatExamenService;

    @Autowired
    private PrescriptionService prescriptionService;

    @Autowired
    private UtilisateurRepository utilisateurRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    // Endpoint pour afficher un admin par ID
    @Acces(Acces.Perimetre.ABONNEMENT_ACTIF)
    @GetMapping("/utilisateurs/afficher/{id}")
    public ResponseEntity<Utilisateur> afficherProfil(@PathVariable Long id,
                                                      @AuthenticationPrincipal Utilisateur patient) {
        if (patient == null || !id.equals(patient.getId())) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(patient);
    }

    // Endpoint pour récupérer les prescriptions du patient connecté
    @ModuleRequis(ModuleStructure.CONSULTATIONS)
    @GetMapping("/Prescription/afficher")
    public ResponseEntity<List<Prescription>> getPrescriptionsByConnectedPatient() {
        try {
            List<Prescription> prescriptions = prescriptionService.getPrescriptionsByConnectedPatient();
            return new ResponseEntity<>(prescriptions, HttpStatus.OK);
        } catch (ResponseStatusException | DataIntegrityViolationException e) {
            throw e; // la vraie raison du refus, lisible à l'écran
        } catch (Exception e) {
            return new ResponseEntity<>(HttpStatus.FORBIDDEN); // 403 Forbidden si ce n'est pas un patient
        }
    }

    // Endpoint pour récupérer les résultats d'examen du patient connecté
    @ModuleRequis(ModuleStructure.LABORATOIRE)
    @GetMapping("/Resultat_Analyse/afficher")
    public ResponseEntity<List<ResultatExamen>> getResultatsByConnectedPatient() {
        try {
            List<ResultatExamen> resultats = resultatExamenService.getResultatsByConnectedPatient();
            return new ResponseEntity<>(resultats, HttpStatus.OK);
        } catch (ResponseStatusException | DataIntegrityViolationException e) {
            throw e; // la vraie raison du refus, lisible à l'écran
        } catch (Exception e) {
            return new ResponseEntity<>(HttpStatus.FORBIDDEN); // 403 Forbidden si ce n'est pas un patient
        }
    }




    // Endpoint pour récupérer les analyses d'un patient
    @ModuleRequis(ModuleStructure.LABORATOIRE)
    @GetMapping("/Analyses/afficher")
    public ResponseEntity<List<Analyse>> getAnalysesByConnectedPatient() {
        try {
            List<Analyse> analyses = analyseService.getAnalysesByConnectedPatient();
            return new ResponseEntity<>(analyses, HttpStatus.OK);
        } catch (ResponseStatusException | DataIntegrityViolationException e) {
            throw e; // la vraie raison du refus, lisible à l'écran
        } catch (Exception e) {
            return new ResponseEntity<>(HttpStatus.FORBIDDEN); // 403 Forbidden si ce n'est pas un patient
        }
    }




    // Endpoint pour récupérer les consultations du patient connecté
    @ModuleRequis(ModuleStructure.CONSULTATIONS)
    @GetMapping("/consultations/afficher")
    public ResponseEntity<List<Consultation>> getConsultationsByPatient() {
        try {
            List<Consultation> consultations = consultationService.getConsultationsByPatient();
            return new ResponseEntity<>(consultations, HttpStatus.OK); // 200 OK
        } catch (NoSuchElementException e) {
            return new ResponseEntity<>(HttpStatus.NOT_FOUND); // 404 Not Found
        } catch (ResponseStatusException | DataIntegrityViolationException e) {
            throw e; // la vraie raison du refus, lisible à l'écran
        } catch (Exception e) {
            // Log l'erreur ici si nécessaire
            return new ResponseEntity<>(HttpStatus.INTERNAL_SERVER_ERROR); // 500 Internal Server Error
        }
    }

    // Le changement de mot de passe passe par PUT /api/auth/mot-de-passe, qui renvoie une nouvelle session.

// Rendez-vous du patient connecté : le service vérifie l'heure, les conflits et que le rendez-vous est bien le sien.

    @ModuleRequis(ModuleStructure.RENDEZ_VOUS)
    @PostMapping("/rendezvous/demander")
    @ResponseStatus(HttpStatus.CREATED)
    public RendezVousPatient demanderRendezVous(@RequestBody DemandeRendezVousRequest request, @AuthenticationPrincipal Utilisateur moi) {
        return RendezVousPatient.de(agenda.demander(patient(moi), request.getEmploiDuTempsId(), request.getHeureDebut(),
                request.getHeureFin(), request.getDescription()));
    }

    @ModuleRequis(ModuleStructure.RENDEZ_VOUS)
    @GetMapping({"/rendezvous/mes-rendezvous", "/rendezvous/afficher/patient"})
    public List<RendezVousPatient> mesRendezVous(@AuthenticationPrincipal Utilisateur moi) {
        return agenda.mesRendezVous(patient(moi)).stream().map(RendezVousPatient::de).toList();
    }

    @ModuleRequis(ModuleStructure.RENDEZ_VOUS)
    @PutMapping("/rendezvous/modifier/{id}")
    public RendezVousPatient modifierRendezVous(@PathVariable int id, @RequestBody RendezVousModifierDTO dto, @AuthenticationPrincipal Utilisateur moi) {
        return RendezVousPatient.de(agenda.modifierParPatient(patient(moi), id, dto.getHeureDebut(), dto.getHeureFin(), dto.getDescription()));
    }

    @ModuleRequis(ModuleStructure.RENDEZ_VOUS)
    @DeleteMapping("/rendezvous/supprimer/{id}")
    public String supprimerRendezVous(@PathVariable int id, @AuthenticationPrincipal Utilisateur moi) {
        agenda.retirerParPatient(patient(moi), id);
        return "Rendez-vous supprimé avec succès.";
    }

    @ModuleRequis(ModuleStructure.RENDEZ_VOUS)
    @GetMapping("/rendezvous/afficher/{id}")
    public RendezVousPatient rendezVous(@PathVariable int id, @AuthenticationPrincipal Utilisateur moi) {
        return RendezVousPatient.de(agenda.duPatient(patient(moi), id));
    }

    @ModuleRequis(ModuleStructure.RENDEZ_VOUS)
    @GetMapping("/EmploisDuTemps/afficher")
    public List<RendezVousPatient.Creneau> disponibilites() { return creneaux(null, null, null); }

    @ModuleRequis(ModuleStructure.RENDEZ_VOUS)
    @GetMapping("/EmploisDuTemps/filter")
    public List<RendezVousPatient.Creneau> filtrerDisponibilites(@RequestParam(required = false) String statut,
            @RequestParam(required = false) String specialite, @RequestParam(required = false) LocalDate jour) {
        return creneaux(statut, specialite, jour);
    }

    private List<RendezVousPatient.Creneau> creneaux(String statut, String specialite, LocalDate jour) {
        return agenda.plagesOuvertes(jour, specialite).stream().map(p -> RendezVousPatient.Creneau.de(p, agenda.complete(p)))
                .filter(c -> statut == null || statut.isBlank() || statut.equalsIgnoreCase(c.status())).toList();
    }

    private static Patient patient(Utilisateur moi) {
        if (moi instanceof Patient p) return p;
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cet espace est réservé aux patients.");
    }
}
