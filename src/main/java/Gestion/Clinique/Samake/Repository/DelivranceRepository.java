package Gestion.Clinique.Samake.Repository;

import Gestion.Clinique.Samake.Model.Delivrance;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DelivranceRepository extends JpaRepository<Delivrance, Long> {
    List<Delivrance> findByDetail_Prescription_IdOrderByIdAsc(Integer prescriptionId);
    boolean existsByDetail_Prescription_Id(Integer prescriptionId);
}
