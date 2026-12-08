package Gestion.Clinique.Samake.Maternite;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface GrossesseRepository extends JpaRepository<Grossesse, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from Grossesse g where g.id = :id")
    Optional<Grossesse> verrouiller(@Param("id") Long id);

    boolean existsByPatient_IdAndStatut(Long patient, Grossesse.Statut statut);

    @Query("select g from Grossesse g join fetch g.patient where g.statut = Gestion.Clinique.Samake.Maternite.Grossesse$Statut.EN_COURS order by g.termePrevu asc, g.id asc")
    List<Grossesse> enCours(Pageable page);

    @Query("""
            select g from Grossesse g join fetch g.patient p
            where g.statut <> Gestion.Clinique.Samake.Maternite.Grossesse$Statut.EN_COURS and g.finLe >= :depuis
            order by g.finLe desc, g.id desc""")
    List<Grossesse> termineesDepuis(@Param("depuis") LocalDate depuis, Pageable page);

    @Query("select g from Grossesse g where g.patient.id = :patient order by g.ouverteLe desc, g.id desc")
    List<Grossesse> dePatiente(@Param("patient") Long patient);
}
