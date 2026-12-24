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

public interface ActeSejourRepository extends JpaRepository<ActeSejour, Long> {
    List<ActeSejour> findBySejour_IdOrderByIdAsc(Long sejourId);
    List<ActeSejour> findBySejour_IdInOrderByIdAsc(Collection<Long> sejours);
}
