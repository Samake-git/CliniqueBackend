package Gestion.Clinique.Samake.Maternite;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SuiviTravailRepository extends JpaRepository<SuiviTravail, Long> {
    List<SuiviTravail> findByGrossesse_IdOrderByFaiteLeAscIdAsc(Long grossesse);
}
