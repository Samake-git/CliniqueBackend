package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Model.Prescription;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.PrescriptionDetail;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.PrescriptionDetailRepository;
import Gestion.Clinique.Samake.Repository.PrescriptionRepository;
import Gestion.Clinique.Samake.Repository.PatientRepository;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import Gestion.Clinique.Samake.Repository.DelivranceRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Date;
import java.util.List;
import java.util.Optional;

@Service
public class PrescriptionService {

    @Autowired
    private PrescriptionRepository prescriptionRepository;

    @Autowired
    private PatientRepository patientRepository;

    @Autowired
    private PrescriptionDetailRepository prescriptionDetailRepository;

    @Autowired
    private UtilisateurRepository utilisateurRepository;

    @Autowired
    private DelivranceRepository delivrances;

    // Méthode pour récupérer l'utilisateur connecté
    private Utilisateur getUtilisateurConnecte() throws Exception {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        return utilisateurRepository.findByEmail(username)
                .orElseThrow(() -> new Exception("Utilisateur non trouvé"));
    }

    // Créer une nouvelle prescription
    public Prescription createPrescription(Prescription prescription) throws Exception {
        // Récupérer l'utilisateur connecté
        Utilisateur utilisateur = getUtilisateurConnecte();

        // Vérifier si le patient existe
        Optional<Patient> patientOpt = patientRepository.findById(prescription.getPatient().getId());
        if (!patientOpt.isPresent()) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Patient introuvable.");
        }

        // Assigner l'utilisateur connecté comme médecin et initialiser la date
        prescription.setId(0);
        prescription.setPatient(patientOpt.get());
        prescription.setMedecin(utilisateur);
        prescription.setDatePrescription(new Date());
        if (prescription.getPrescriptionDetails() != null) {
            for (PrescriptionDetail detail : prescription.getPrescriptionDetails()) {
                detail.setId(0);
                detail.setPrescription(prescription);
            }
        }

        // Sauvegarder la prescription
        return prescriptionRepository.save(prescription);
    }


    // Récupérer toutes les prescriptions
    public List<Prescription> getAllPrescriptions() {
        return prescriptionRepository.findAll();
    }

    // Récupérer une prescription par ID
    public Optional<Prescription> getPrescriptionById(Integer id) {
        return prescriptionRepository.findById(id);
    }

    // Mettre à jour une prescription existante
    @Transactional
    public Prescription updatePrescription(Integer id, Prescription updatedPrescription) {
        Optional<Prescription> existingPrescription = prescriptionRepository.findForUpdateById(id);
        if (existingPrescription.isPresent()) {
            Prescription prescription = existingPrescription.get();
            verifierModifiable(id);
            if (updatedPrescription.getDatePrescription() != null) prescription.setDatePrescription(updatedPrescription.getDatePrescription());
            prescription.setCommentaire(updatedPrescription.getCommentaire());
            if (updatedPrescription.getPatient() != null) prescription.setPatient(updatedPrescription.getPatient());
            // Le prescripteur reste celui qui a rédigé : une correction ne l’efface pas et n’en nomme pas un autre.
            return prescriptionRepository.save(prescription);
        } else {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Prescription introuvable.");
        }
    }

    // Supprimer une prescription par ID
    @Transactional
    public void deletePrescription(Integer id) {
        prescriptionRepository.findForUpdateById(id).ifPresent(prescription -> {
            verifierModifiable(id);
            prescriptionRepository.delete(prescription);
        });
    }

    private void verifierModifiable(int id) {
        if (delivrances.existsByDetail_Prescription_Id(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cette ordonnance possède un historique de délivrance.");
        }
    }

    // Méthode pour récupérer tous les détails de prescription par ID de prescription
    public List<PrescriptionDetail> getDetailsByPrescriptionId(Integer prescriptionId) {
        return prescriptionDetailRepository.findByPrescriptionId(prescriptionId);
    }


    // Récupérer les prescriptions pour le patient connecté
    public List<Prescription> getPrescriptionsByConnectedPatient() throws Exception {
        // Récupérer l'utilisateur connecté
        Utilisateur utilisateur = getUtilisateurConnecte();

        // Vérifier si l'utilisateur est un patient
        if (!(utilisateur instanceof Patient)) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN, "Réservé au patient connecté.");
        }

        // Récupérer le patient
        Patient patient = (Patient) utilisateur;

        // Récupérer les prescriptions associées au patient
        return prescriptionRepository.findByPatient(patient);
    }
}
