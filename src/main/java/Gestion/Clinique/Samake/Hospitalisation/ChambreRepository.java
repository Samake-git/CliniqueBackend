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

public interface ChambreRepository extends JpaRepository<Chambre, Long> {
    @Query("select c from Chambre c join fetch c.unite order by c.unite.nom, c.numero, c.id")
    List<Chambre> toutes();
    boolean existsByUnite_IdAndNumeroIgnoreCase(Long uniteId, String numero);
}
