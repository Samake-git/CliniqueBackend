package Gestion.Clinique.Samake.Repository;

import Gestion.Clinique.Samake.Model.Delivrance;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DelivranceRepository extends JpaRepository<Delivrance, Long> {
    List<Delivrance> findByDetail_Prescription_IdOrderByIdAsc(Integer prescriptionId);
    boolean existsByDetail_Prescription_Id(Integer prescriptionId);

    @org.springframework.data.jpa.repository.Query("select d from Delivrance d join fetch d.detail join fetch d.lot where d.detail.prescription.id in :ids order by d.id")
    List<Delivrance> desOrdonnances(@org.springframework.data.repository.query.Param("ids") java.util.Collection<Integer> ids);

    /** Ordonnances servies depuis la date donnée et dont tout n'est pas encaissé : la caisse y cherche ce qui reste à payer. */
    @org.springframework.data.jpa.repository.Query("""
            select p.id from Prescription p where (:patient is null or p.patient.id = :patient)
              and exists (select 1 from Delivrance d where d.detail.prescription = p and d.annuleLe is null and d.horodatage >= :depuis)
              and (select coalesce(sum(v.quantite * v.prixUnitaire), 0) from Delivrance v where v.detail.prescription = p and v.annuleLe is null)
                > (select coalesce(sum(r.montant), 0) from ReglementPharmacie r where r.prescription = p and r.annuleLe is null)
            order by p.id""")
    List<Integer> ordonnancesNonSoldees(@org.springframework.data.repository.query.Param("depuis") java.time.Instant depuis,
                                           @org.springframework.data.repository.query.Param("patient") Long patient);
}
