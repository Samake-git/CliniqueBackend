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

public interface LitRepository extends JpaRepository<Lit, Long> {
    @Query("select l from Lit l join fetch l.chambre c join fetch c.unite u order by u.nom, u.id, c.numero, c.id, l.numero, l.id")
    List<Lit> plan();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from Lit l where l.id = :id")
    Optional<Lit> verrouiller(@Param("id") Long id);

    boolean existsByChambre_IdAndNumeroIgnoreCase(Long chambreId, String numero);
}
