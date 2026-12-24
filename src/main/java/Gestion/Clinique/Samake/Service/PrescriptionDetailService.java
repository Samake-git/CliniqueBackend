package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Model.PrescriptionDetail;
import Gestion.Clinique.Samake.Model.Prescription;
import Gestion.Clinique.Samake.Repository.PrescriptionDetailRepository;
import Gestion.Clinique.Samake.Repository.PrescriptionRepository;
import Gestion.Clinique.Samake.Repository.DelivranceRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

@Service
public class PrescriptionDetailService {

    @Autowired
    private PrescriptionDetailRepository prescriptionDetailRepository;

    @Autowired
    private PrescriptionRepository prescriptionRepository;

    @Autowired
    private DelivranceRepository delivrances;

    // Créer un nouveau détail de prescription
    @Transactional
    public PrescriptionDetail createPrescriptionDetail(PrescriptionDetail prescriptionDetail) throws Exception {
        if (prescriptionDetail.getPrescription() == null) {
            throw new IllegalArgumentException("Indiquez la prescription à compléter.");
        }
        // Vérifier si la prescription existe
        Optional<Prescription> prescriptionOpt = prescriptionRepository.findForUpdateById(prescriptionDetail.getPrescription().getId());
        if (!prescriptionOpt.isPresent()) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Prescription introuvable.");
        }
        verifierModifiable(prescriptionOpt.get().getId());

        // Associer le détail à la prescription
        prescriptionDetail.setId(0);
        prescriptionDetail.setPrescription(prescriptionOpt.get());
        Posologie.completer(prescriptionDetail, null);
        return prescriptionDetailRepository.save(prescriptionDetail);
    }


    // Récupérer tous les détails de prescription
    public List<PrescriptionDetail> getAllPrescriptionDetails() {
        return prescriptionDetailRepository.findAll();
    }

    // Récupérer un détail de prescription par ID
    // Récupérer tous les détails pour une prescription donnée
    public List<PrescriptionDetail> getPrescriptionDetailsByPrescriptionId(Integer prescriptionId) {
        return prescriptionDetailRepository.findByPrescriptionId(prescriptionId);
    }

    // Mettre à jour un détail de prescription existant
    @Transactional
    public PrescriptionDetail updatePrescriptionDetail(Integer id, PrescriptionDetail updatedPrescriptionDetail) {
        Optional<PrescriptionDetail> existingDetailOpt = prescriptionDetailRepository.findById(id);
        if (existingDetailOpt.isPresent()) {
            PrescriptionDetail detail = existingDetailOpt.get();
            verifierModifiable(detail.getPrescription().getId());
            detail.setNomMedicament(updatedPrescriptionDetail.getNomMedicament());
            detail.setDosage(updatedPrescriptionDetail.getDosage());
            detail.setFrequence(updatedPrescriptionDetail.getFrequence());
            detail.setDuree(updatedPrescriptionDetail.getDuree());
            detail.setInstructions(updatedPrescriptionDetail.getInstructions());
            detail.setForme(updatedPrescriptionDetail.getForme());
            detail.setVoie(updatedPrescriptionDetail.getVoie());
            detail.setQuantite(updatedPrescriptionDetail.getQuantite());
            detail.setRenouvellements(updatedPrescriptionDetail.getRenouvellements());
            detail.setNonSubstituable(updatedPrescriptionDetail.getNonSubstituable());
            detail.setDatePremierDose(updatedPrescriptionDetail.getDatePremierDose());
            detail.setHeurePremierDose(updatedPrescriptionDetail.getHeurePremierDose());
            Posologie.completer(detail, null);
            return prescriptionDetailRepository.save(detail);
        } else {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Médicament introuvable sur cette ordonnance.");
        }
    }

    // Supprimer un détail de prescription par ID
    @Transactional
    public void deletePrescriptionDetail(Integer id) {
        prescriptionDetailRepository.findById(id).ifPresent(detail -> {
            verifierModifiable(detail.getPrescription().getId());
            prescriptionDetailRepository.delete(detail);
        });
    }

    private void verifierModifiable(int id) {
        prescriptionRepository.findForUpdateById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ordonnance introuvable."));
        if (delivrances.existsByDetail_Prescription_Id(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cette ordonnance possède un historique de délivrance.");
        }
    }
}
