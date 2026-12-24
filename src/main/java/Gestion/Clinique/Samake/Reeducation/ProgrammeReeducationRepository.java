package Gestion.Clinique.Samake.Reeducation;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProgrammeReeducationRepository extends JpaRepository<ProgrammeReeducation, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from ProgrammeReeducation p where p.id = :id")
    Optional<ProgrammeReeducation> verrouiller(@Param("id") Long id);

    @Query("select p from ProgrammeReeducation p join fetch p.patient where p.statut in :statuts order by p.id desc")
    List<ProgrammeReeducation> parStatuts(@Param("statuts") Collection<ProgrammeReeducation.Statut> statuts);

    /**
     * Programmes qui ne sont pas soldés : les séances faites (ou le forfait) dépassent ce qui a été encaissé. Les fiches des
     * patients ne sont pas jointes (la base parcourrait toutes celles de la structure) : elles se lisent à la demande.
     */
    @Query("""
        select p from ProgrammeReeducation p where (:patient is null or p.patient.id = :patient)
          and (case when p.facturation = Gestion.Clinique.Samake.Reeducation.ProgrammeReeducation.Facturation.FORFAIT then coalesce(p.montantForfait, 0)
               else (select coalesce(sum(s.tarif), 0) from SeanceReeducation s where s.programme = p
                     and s.statut = Gestion.Clinique.Samake.Reeducation.SeanceReeducation.Statut.REALISEE) end)
            > (select coalesce(sum(r.montant), 0) from ReglementReeducation r where r.programme = p and r.annuleLe is null)
        order by p.id desc
        """)
    List<ProgrammeReeducation> nonSoldes(@Param("patient") Long patient);

    /** Liste des programmes, filtrée par statut et par patient (nom, téléphone ou nº de dossier) ou indication. */
    @Query(value = """
        select p from ProgrammeReeducation p join fetch p.patient pa where (:statut is null or p.statut = :statut)
          and (:motif = '%%' or lower(concat(coalesce(pa.prenom, ''), ' ', coalesce(pa.nom, ''), ' ', coalesce(pa.phone, ''), ' ',
               coalesce(pa.numeroDossier, ''), ' ', coalesce(p.indication, ''))) like :motif escape '\\')
        order by p.id desc
        """, countQuery = """
        select count(p) from ProgrammeReeducation p join p.patient pa where (:statut is null or p.statut = :statut)
          and (:motif = '%%' or lower(concat(coalesce(pa.prenom, ''), ' ', coalesce(pa.nom, ''), ' ', coalesce(pa.phone, ''), ' ',
               coalesce(pa.numeroDossier, ''), ' ', coalesce(p.indication, ''))) like :motif escape '\\')
        """)
    Page<ProgrammeReeducation> rechercher(@Param("statut") ProgrammeReeducation.Statut statut, @Param("motif") String motif, Pageable page);

    List<ProgrammeReeducation> findByPatient_IdOrderByIdDesc(Long patientId);

    @Query("select p from ProgrammeReeducation p where p.dateFin >= :du and p.dateFin <= :au and p.statut in (Gestion.Clinique.Samake.Reeducation.ProgrammeReeducation.Statut.TERMINE, Gestion.Clinique.Samake.Reeducation.ProgrammeReeducation.Statut.ABANDONNE)")
    List<ProgrammeReeducation> closEntre(@Param("du") java.time.LocalDate du, @Param("au") java.time.LocalDate au);

    @Query("select p from ProgrammeReeducation p where p.dateDebut >= :du and p.dateDebut <= :au")
    List<ProgrammeReeducation> ouvertsEntre(@Param("du") java.time.LocalDate du, @Param("au") java.time.LocalDate au);
}
