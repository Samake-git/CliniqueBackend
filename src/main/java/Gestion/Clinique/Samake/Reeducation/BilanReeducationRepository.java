package Gestion.Clinique.Samake.Reeducation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface BilanReeducationRepository extends JpaRepository<BilanReeducation, Long> {
    List<BilanReeducation> findByProgramme_IdOrderByFaitLeAscIdAsc(Long programmeId);
    List<BilanReeducation> findByProgramme_IdIn(Collection<Long> ids);
}
