package Gestion.Clinique.Samake.Reeducation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface ObjectifReeducationRepository extends JpaRepository<ObjectifReeducation, Long> {
    List<ObjectifReeducation> findByProgramme_IdOrderByIdAsc(Long programmeId);
    List<ObjectifReeducation> findByProgramme_IdIn(Collection<Long> ids);
}
