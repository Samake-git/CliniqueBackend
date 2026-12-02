package Gestion.Clinique.Samake.Repository;


import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.Prescription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;

public interface PrescriptionRepository extends JpaRepository<Prescription, Integer> {
    List<Prescription> findByPatient(Patient patient);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Prescription> findForUpdateById(Integer id);
}
