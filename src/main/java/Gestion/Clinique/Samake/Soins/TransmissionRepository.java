package Gestion.Clinique.Samake.Soins;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TransmissionRepository extends JpaRepository<Transmission, Long> {
    List<Transmission> findBySejour_IdOrderByCreeLeDescIdDesc(Long sejour, Pageable page);
}
