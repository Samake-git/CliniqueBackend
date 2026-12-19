package Gestion.Clinique.Samake.Repository;
import Gestion.Clinique.Samake.Model.Analyse;
import Gestion.Clinique.Samake.Model.ResultatExamen;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;


@Repository
public interface ResultatExamenRepository extends JpaRepository<ResultatExamen, Integer> {

    List<ResultatExamen> findByAnalyse(Analyse analyse);

    @Query("""
            select r from ResultatExamen r join r.analyse a
            where a.patient.id = :patientId and
                ((a.versionRapport is null and r.versionRapport is null) or r.versionRapport = a.versionRapport)
            order by r.dateExamen desc, r.id asc
            """)
    List<ResultatExamen> trouverResultatsPourPatient(Long patientId);

    @Query("select r from ResultatExamen r left join r.analyse a where a.etape is null")
    List<ResultatExamen> trouverResultatsHistoriques();

    /** Résultats saisis hors circuit laboratoire, une page à la fois, filtrés par examen, patient ou type d'analyse. */
    @Query("""
        select r from ResultatExamen r left join r.analyse a left join a.patient p left join a.typeAnalyse t left join a.user prescripteur
        where a.etape is null and (:prescripteur is null or prescripteur.id = :prescripteur) and (:motif = '%%'
          or lower(concat(coalesce(r.nomExamen, ''), ' ', coalesce(p.prenom, ''), ' ', coalesce(p.nom, ''), ' ',
                          coalesce(t.nom, ''))) like :motif escape '\\')
        """)
    org.springframework.data.domain.Page<ResultatExamen> rechercher(String motif, Long prescripteur, org.springframework.data.domain.Pageable page);

}
