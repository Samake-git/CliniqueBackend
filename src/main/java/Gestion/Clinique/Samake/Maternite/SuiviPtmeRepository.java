package Gestion.Clinique.Samake.Maternite;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SuiviPtmeRepository extends JpaRepository<SuiviPtme, Long> {
    Optional<SuiviPtme> findByGrossesse_Id(Long grossesse);

    List<SuiviPtme> findByGrossesse_IdIn(Collection<Long> grossesses);
}
