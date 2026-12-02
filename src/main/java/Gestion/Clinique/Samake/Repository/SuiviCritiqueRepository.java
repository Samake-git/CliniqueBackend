package Gestion.Clinique.Samake.Repository;

import Gestion.Clinique.Samake.Model.SuiviCritique;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface SuiviCritiqueRepository extends JpaRepository<SuiviCritique, Long> {
    @Query("""
            select s from SuiviCritique s, Analyse a where a.id = s.analyseId
              and (:historique = true or (a.versionRapport = s.revision and s.confirmeLe is null))
            order by s.ouvertLe asc, s.id asc
            """)
    Slice<SuiviCritique> file(boolean historique, Pageable page);

    @Query("""
            select count(s) from SuiviCritique s, Analyse a where a.id = s.analyseId
              and a.versionRapport = s.revision and s.confirmeLe is null
            """)
    long compterEnAttente();
}
