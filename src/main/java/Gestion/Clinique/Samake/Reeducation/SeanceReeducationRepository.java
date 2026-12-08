package Gestion.Clinique.Samake.Reeducation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface SeanceReeducationRepository extends JpaRepository<SeanceReeducation, Long> {

    List<SeanceReeducation> findByProgramme_IdOrderByDebutAscIdAsc(Long programmeId);

    @Query("select s from SeanceReeducation s where s.programme.id in :ids order by s.debut, s.id")
    List<SeanceReeducation> desProgrammes(@Param("ids") Collection<Long> ids);

    @Query("""
        select s from SeanceReeducation s join fetch s.programme p join fetch p.patient
        where s.debut >= :debut and s.debut < :fin order by s.debut, s.id
        """)
    List<SeanceReeducation> entre(@Param("debut") LocalDateTime debut, @Param("fin") LocalDateTime fin);

    /**
     * Séances actives qui commencent dans la fenêtre donnée, pour le même thérapeute ou le même patient :
     * le chevauchement exact est vérifié ensuite avec la durée de chaque séance.
     */
    @Query("""
        select s from SeanceReeducation s join fetch s.programme p join fetch p.patient pa
        where s.statut in :actifs and s.debut < :fin and s.debut > :avant
          and (s.therapeuteId = :therapeute or pa.id = :patient)
        """)
    List<SeanceReeducation> autour(@Param("avant") LocalDateTime avant, @Param("fin") LocalDateTime fin,
                                   @Param("therapeute") Long therapeute, @Param("patient") Long patient,
                                   @Param("actifs") Collection<SeanceReeducation.Statut> actifs);
}
