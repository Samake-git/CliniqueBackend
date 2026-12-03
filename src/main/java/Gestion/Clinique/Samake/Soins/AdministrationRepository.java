package Gestion.Clinique.Samake.Soins;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AdministrationRepository extends JpaRepository<Administration, Long> {
    Optional<Administration> findByReference(String reference);

    boolean existsByActe_Id(Long acte);

    /** Administrations prévues ou faites dans l'intervalle, pour les lignes données. */
    @Query("""
            select a from Administration a where a.ligne.id in :lignes
              and ((a.prevueLe >= :debut and a.prevueLe < :fin) or (a.prevueLe is null and a.faiteLe >= :debut and a.faiteLe < :fin))
            order by a.faiteLe asc, a.id asc""")
    List<Administration> entre(@Param("lignes") Collection<Long> lignes, @Param("debut") Instant debut, @Param("fin") Instant fin);

    @Query("select a from Administration a where a.ligne.id = :ligne and a.prevueLe = :prevue and a.annuleLe is null")
    List<Administration> actives(@Param("ligne") Long ligne, @Param("prevue") Instant prevue);
}
