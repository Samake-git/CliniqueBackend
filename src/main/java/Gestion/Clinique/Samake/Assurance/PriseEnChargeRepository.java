package Gestion.Clinique.Samake.Assurance;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface PriseEnChargeRepository extends JpaRepository<PriseEnCharge, Long> {
    @Query("""
            select p from PriseEnCharge p join fetch p.couverture c join fetch c.convention join fetch p.organisme left join fetch p.bordereau
            where p.source = :source and p.sourceId = :id""")
    Optional<PriseEnCharge> duDocument(@Param("source") PriseEnCharge.Source source, @Param("id") Long id);

    List<PriseEnCharge> findBySourceAndSourceIdIn(PriseEnCharge.Source source, java.util.Collection<Long> ids);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PriseEnCharge p where p.id = :id")
    Optional<PriseEnCharge> verrouiller(@Param("id") Long id);

    @Query("""
            select p from PriseEnCharge p join fetch p.couverture where p.organisme.id = :organisme and p.bordereau is null
              and p.creeLe >= :debut and p.creeLe < :fin order by p.creeLe, p.id""")
    List<PriseEnCharge> aFacturer(@Param("organisme") Long organisme, @Param("debut") Instant debut, @Param("fin") Instant fin);

    @Query("select p from PriseEnCharge p join fetch p.couverture where p.organisme.id = :organisme and p.bordereau is null order by p.creeLe, p.id")
    List<PriseEnCharge> nonFacturees(@Param("organisme") Long organisme);

    List<PriseEnCharge> findByBordereau_IdOrderByCreeLeAscIdAsc(Long bordereau);

    List<PriseEnCharge> findByBordereauIsNull();

    @Query("select p from PriseEnCharge p where p.bordereau is not null")
    List<PriseEnCharge> facturees();
}
