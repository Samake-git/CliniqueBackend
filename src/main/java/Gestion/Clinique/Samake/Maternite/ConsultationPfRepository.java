package Gestion.Clinique.Samake.Maternite;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface ConsultationPfRepository extends JpaRepository<ConsultationPf, Long> {
    List<ConsultationPf> findByPatient_IdOrderByFaiteLeAscIdAsc(Long patient);

    /** Consultations PF actives qui ont un rendez-vous jusqu'à une date (les plus récentes d'abord). */
    @Query("""
            select c from ConsultationPf c join fetch c.patient
            where c.annuleLe is null and c.prochainRendezVous is not null and c.prochainRendezVous <= :jusqua
            order by c.prochainRendezVous asc, c.id asc""")
    List<ConsultationPf> rendezVousJusqua(@Param("jusqua") LocalDate jusqua, Pageable page);

    @Query("select c from ConsultationPf c where c.annuleLe is null and c.patient.id in :patients order by c.faiteLe asc, c.id asc")
    List<ConsultationPf> desPatientes(@Param("patients") java.util.Collection<Long> patients);

    @Query("select count(c) from ConsultationPf c where c.annuleLe is null and c.faiteLe >= :depuis")
    long depuis(@Param("depuis") LocalDate depuis);
}
