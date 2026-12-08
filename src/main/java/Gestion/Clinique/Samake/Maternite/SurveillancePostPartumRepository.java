package Gestion.Clinique.Samake.Maternite;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SurveillancePostPartumRepository extends JpaRepository<SurveillancePostPartum, Long> {
    List<SurveillancePostPartum> findByGrossesse_IdOrderByFaiteLeAscIdAsc(Long grossesse);
}
