package Gestion.Clinique.Samake.Hospitalisation;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PlacementRepository extends JpaRepository<Placement, Long> {
    @Query("select p from Placement p join fetch p.lit l join fetch l.chambre c join fetch c.unite where p.sejour.id = :sejour order by p.id")
    List<Placement> duSejour(@Param("sejour") Long sejour);

    @Query("select p from Placement p join fetch p.lit l join fetch l.chambre c join fetch c.unite where p.sejour.id in :sejours order by p.id")
    List<Placement> desSejours(@Param("sejours") Collection<Long> sejours);
}
