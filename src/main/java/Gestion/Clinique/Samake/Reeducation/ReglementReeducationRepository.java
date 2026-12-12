package Gestion.Clinique.Samake.Reeducation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface ReglementReeducationRepository extends JpaRepository<ReglementReeducation, Long> {
    List<ReglementReeducation> findByProgramme_IdOrderByIdAsc(Long programmeId);

    /** Règlement passé par la caisse centrale (référence dérivée du reçu). */
    java.util.Optional<ReglementReeducation> findFirstByReferenceSaisie(String referenceSaisie);

    @Query("select r from ReglementReeducation r where r.programme.id in :ids")
    List<ReglementReeducation> desProgrammes(@Param("ids") Collection<Long> ids);

    List<Gestion.Clinique.Samake.Repository.ReglementFactureRepository.Encaissement>
        findByAnnuleLeIsNullAndDatePaiementGreaterThanEqualAndDatePaiementLessThan(Instant debut, Instant fin);

    @Query("select coalesce(sum(r.montant), 0) from ReglementReeducation r where r.annuleLe is null")
    long totalEncaissements();
}
