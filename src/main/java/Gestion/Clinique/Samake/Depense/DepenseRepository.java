package Gestion.Clinique.Samake.Depense;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

interface DepenseRepository extends JpaRepository<Depense, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Depense d where d.id = :id")
    Optional<Depense> verrouiller(@Param("id") Long id);

    @Query(value = """
            select d from Depense d join fetch d.categorie c left join fetch d.fournisseur f
            where (:statut is null or d.statut = :statut) and (:categorie is null or c.id = :categorie)
              and (:service is null or d.service = :service)
              and d.dateDepense >= :du and d.dateDepense <= :au
              and lower(concat(d.libelle, ' ', coalesce(d.beneficiaire, ''), ' ', coalesce(f.nom, ''), ' ',
                   coalesce(d.pieceReference, ''), ' ', c.libelle)) like :motif
            order by d.dateDepense desc, d.id desc""",
           countQuery = """
            select count(d) from Depense d join d.categorie c left join d.fournisseur f
            where (:statut is null or d.statut = :statut) and (:categorie is null or c.id = :categorie)
              and (:service is null or d.service = :service)
              and d.dateDepense >= :du and d.dateDepense <= :au
              and lower(concat(d.libelle, ' ', coalesce(d.beneficiaire, ''), ' ', coalesce(f.nom, ''), ' ',
                   coalesce(d.pieceReference, ''), ' ', c.libelle)) like :motif""")
    Page<Depense> rechercher(@Param("statut") Depense.Statut statut, @Param("categorie") Long categorie, @Param("service") String service,
                             @Param("du") LocalDate du, @Param("au") LocalDate au, @Param("motif") String motif, Pageable page);

    /** Montant engagé de la recherche (hors rejetées et annulées). */
    @Query("""
            select coalesce(sum(d.montant), 0) from Depense d join d.categorie c left join d.fournisseur f
            where (:statut is null or d.statut = :statut) and (:categorie is null or c.id = :categorie)
              and (:service is null or d.service = :service)
              and d.dateDepense >= :du and d.dateDepense <= :au
              and lower(concat(d.libelle, ' ', coalesce(d.beneficiaire, ''), ' ', coalesce(f.nom, ''), ' ',
                   coalesce(d.pieceReference, ''), ' ', c.libelle)) like :motif
              and d.statut not in ('REJETEE', 'ANNULEE')""")
    long montant(@Param("statut") Depense.Statut statut, @Param("categorie") Long categorie, @Param("service") String service,
                 @Param("du") LocalDate du, @Param("au") LocalDate au, @Param("motif") String motif);

    @Query("select d from Depense d join fetch d.categorie left join fetch d.fournisseur where d.statut in :statuts order by d.dateDepense asc, d.id asc")
    List<Depense> parStatuts(@Param("statuts") Collection<Depense.Statut> statuts);

    @Query("""
            select d from Depense d join fetch d.categorie left join fetch d.fournisseur
            where d.statut in :statuts and d.dateDepense >= :du and d.dateDepense <= :au order by d.dateDepense asc, d.id asc""")
    List<Depense> periode(@Param("statuts") Collection<Depense.Statut> statuts, @Param("du") LocalDate du, @Param("au") LocalDate au);

    @Query("select d from Depense d where d.statut = 'PAYEE' and d.payeLe >= :debut and d.payeLe < :fin order by d.payeLe asc")
    List<Depense> payeesEntre(@Param("debut") Instant debut, @Param("fin") Instant fin);

    boolean existsByRecurrenceIdAndPeriode(Long recurrenceId, String periode);
}
