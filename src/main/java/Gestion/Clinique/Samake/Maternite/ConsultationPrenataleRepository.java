package Gestion.Clinique.Samake.Maternite;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface ConsultationPrenataleRepository extends JpaRepository<ConsultationPrenatale, Long> {
    List<ConsultationPrenatale> findByGrossesse_IdOrderByFaiteLeAscIdAsc(Long grossesse);

    @Query("select c from ConsultationPrenatale c where c.grossesse.id in :grossesses and c.annuleLe is null order by c.faiteLe asc, c.id asc")
    List<ConsultationPrenatale> desGrossesses(@Param("grossesses") Collection<Long> grossesses);
}
