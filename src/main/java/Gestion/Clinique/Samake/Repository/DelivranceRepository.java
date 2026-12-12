package Gestion.Clinique.Samake.Repository;

import Gestion.Clinique.Samake.Model.Delivrance;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DelivranceRepository extends JpaRepository<Delivrance, Long> {
    List<Delivrance> findByDetail_Prescription_IdOrderByIdAsc(Integer prescriptionId);
    boolean existsByDetail_Prescription_Id(Integer prescriptionId);

    /** Ordonnances servies depuis la date donnée (délivrance active) : la caisse y cherche ce qui reste à payer. */
    @org.springframework.data.jpa.repository.Query("""
            select distinct d.detail.prescription.id from Delivrance d where d.annuleLe is null and d.horodatage >= :depuis""")
    List<Integer> ordonnancesServiesDepuis(@org.springframework.data.repository.query.Param("depuis") java.time.Instant depuis);
}
