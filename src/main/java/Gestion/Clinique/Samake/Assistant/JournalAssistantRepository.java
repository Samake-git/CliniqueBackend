package Gestion.Clinique.Samake.Assistant;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface JournalAssistantRepository extends JpaRepository<JournalAssistant, Long> {

    @Query("select j.intention, j.statut, count(j), avg(j.dureeMs), max(j.dureeMs) from JournalAssistant j "
        + "where j.horodatage >= :depuis group by j.intention, j.statut order by count(j) desc")
    List<Object[]> statistiques(@Param("depuis") Instant depuis);

    long countBySuspectTrueAndHorodatageAfter(Instant depuis);
}
