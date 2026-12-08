package Gestion.Clinique.Samake.Abonnement;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;

public interface ConsommationUsageRepository extends JpaRepository<ConsommationUsage, Long> {
    interface ParModule {
        ModuleStructure getModule();
        long getQuantite();
    }

    interface ParJour {
        LocalDate getJour();
        long getQuantite();
    }

    @Query("""
        select c.module as module, count(c) as quantite from ConsommationUsage c
        where c.structureId = :structureId and c.jour between :debut and :fin group by c.module""")
    List<ParModule> totalParModule(long structureId, LocalDate debut, LocalDate fin);

    @Query("""
        select c.jour as jour, count(c) as quantite from ConsommationUsage c
        where c.structureId = :structureId and c.jour between :debut and :fin group by c.jour order by c.jour""")
    List<ParJour> totalParJour(long structureId, LocalDate debut, LocalDate fin);

    @Query("select distinct c.structureId from ConsommationUsage c where c.jour between :debut and :fin")
    List<Long> structuresActives(LocalDate debut, LocalDate fin);

    long countByStructureIdAndModule(long structureId, ModuleStructure module);
}
