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
