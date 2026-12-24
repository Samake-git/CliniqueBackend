package Gestion.Clinique.Samake.Repository;

import Gestion.Clinique.Samake.Model.ReglementPharmacie;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;

public interface ReglementPharmacieRepository extends JpaRepository<ReglementPharmacie, Long> {
    List<ReglementPharmacie> findByPrescription_IdOrderByIdAsc(Integer prescriptionId);
    List<ReglementPharmacie> findByPrescription_IdInOrderByIdAsc(java.util.Collection<Integer> ids);

    /** Règlement passé par la caisse centrale (référence dérivée du reçu). */
    java.util.Optional<ReglementPharmacie> findFirstByReferenceSaisie(String referenceSaisie);
    List<ReglementFactureRepository.Encaissement> findByAnnuleLeIsNullAndDatePaiementGreaterThanEqualAndDatePaiementLessThan(
            Instant debut, Instant fin);

    @Query("select coalesce(sum(r.montant), 0) from ReglementPharmacie r where r.annuleLe is null")
    long totalEncaissements();
}
