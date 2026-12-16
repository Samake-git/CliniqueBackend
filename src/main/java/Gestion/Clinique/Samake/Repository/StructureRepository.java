package Gestion.Clinique.Samake.Repository;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Structure;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface StructureRepository extends JpaRepository<Structure, Long> {

    /**
     * Une page d'établissements pour l'administration de la plateforme : recherche (nom, e-mail, téléphone, adresse, numéro),
     * état de l'abonnement et module souscrit. La base ne renvoie que les lignes affichées, même avec des dizaines de milliers d'établissements.
     */
    @Query("""
        select s from Structure s
        where (:motif = '%%' or lower(concat(coalesce(s.nom, ''), ' ', coalesce(s.email, ''), ' ', coalesce(s.telephone, ''), ' ',
                                coalesce(s.adresse, ''), ' ', coalesce(s.typeStructure, ''), ' ', cast(s.id as string))) like :motif escape '\\')
          and (:etat = 'TOUS'
            or (:etat = 'SUSPENDUE' and s.active = false)
            or (:etat = 'EXPIREE' and s.active = true and s.abonnementJusquau < :aujourdhui)
            or (:etat = 'EXPIRE_BIENTOT' and s.active = true and s.abonnementJusquau >= :aujourdhui and s.abonnementJusquau <= :limite)
            or (:etat = 'ACTIVE' and s.active = true and (s.abonnementJusquau is null or s.abonnementJusquau >= :aujourdhui) and s.modules is not empty)
            or (:etat = 'SANS_MODULE' and s.active = true and (s.abonnementJusquau is null or s.abonnementJusquau >= :aujourdhui) and s.modules is empty))
          and (:module is null or :module member of s.modules)
        """)
    Page<Structure> rechercher(@Param("motif") String motif, @Param("etat") String etat, @Param("module") ModuleStructure module,
                               @Param("aujourdhui") LocalDate aujourdhui, @Param("limite") LocalDate limite, Pageable page);

    long countByActiveFalse();

    @Query("select count(s) from Structure s where s.active = true and s.abonnementJusquau < :aujourdhui")
    long expirees(@Param("aujourdhui") LocalDate aujourdhui);

    @Query("select count(s) from Structure s where s.active = true and s.abonnementJusquau >= :aujourdhui and s.abonnementJusquau <= :limite")
    long expirentBientot(@Param("aujourdhui") LocalDate aujourdhui, @Param("limite") LocalDate limite);

    @Query("select count(s) from Structure s where s.active = true and (s.abonnementJusquau is null or s.abonnementJusquau >= :aujourdhui) and s.modules is empty")
    long sansModule(@Param("aujourdhui") LocalDate aujourdhui);

    /** Établissements en service par module : base du revenu mensuel attendu. */
    @Query("""
        select m, count(s) from Structure s join s.modules m
        where s.active = true and (s.abonnementJusquau is null or s.abonnementJusquau >= :aujourdhui)
        group by m
        """)
    List<Object[]> enServiceParModule(@Param("aujourdhui") LocalDate aujourdhui);
}
