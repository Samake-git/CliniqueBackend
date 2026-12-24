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
              and (:tous = true or a.user.id = :prescripteur)
            order by s.ouvertLe asc, s.id asc
            """)
    Slice<SuiviCritique> file(boolean historique, boolean tous, long prescripteur, Pageable page);

    @Query("""
            select count(s) from SuiviCritique s, Analyse a where a.id = s.analyseId
              and a.versionRapport = s.revision and s.confirmeLe is null
              and (:tous = true or a.user.id = :prescripteur)
            """)
    long compterEnAttente(boolean tous, long prescripteur);
}
