package Gestion.Clinique.Samake.Reeducation;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PrescriptionReeducationRepository extends JpaRepository<PrescriptionReeducation, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PrescriptionReeducation p where p.id = :id")
    Optional<PrescriptionReeducation> verrouiller(@Param("id") Long id);

    @Query("select p from PrescriptionReeducation p join fetch p.patient where p.statut = :statut order by p.creeLe asc")
    List<PrescriptionReeducation> parStatut(@Param("statut") PrescriptionReeducation.Statut statut);

    @Query("select p from PrescriptionReeducation p join fetch p.patient where p.statut <> :statut order by p.traiteeLe desc")
    List<PrescriptionReeducation> traitees(@Param("statut") PrescriptionReeducation.Statut statut, org.springframework.data.domain.Pageable page);

    List<PrescriptionReeducation> findByPatient_IdOrderByIdDesc(Long patientId);

    boolean existsByPatient_IdAndStatut(Long patientId, PrescriptionReeducation.Statut statut);
}
