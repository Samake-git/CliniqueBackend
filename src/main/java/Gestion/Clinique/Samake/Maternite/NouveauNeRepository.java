package Gestion.Clinique.Samake.Maternite;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface NouveauNeRepository extends JpaRepository<NouveauNe, Long> {
    List<NouveauNe> findByAccouchement_IdOrderByRangAsc(Long accouchement);

    List<NouveauNe> findByAccouchement_IdIn(Collection<Long> accouchements);
}
