package Gestion.Clinique.Samake.Caisse;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface SessionCaisseRepository extends JpaRepository<SessionCaisse, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from SessionCaisse s where s.caissierId = :caissier and s.statut = 'OUVERTE' order by s.id desc")
    List<SessionCaisse> ouvertesVerrou(@Param("caissier") Long caissier);

    @Query("select s from SessionCaisse s where s.caissierId = :caissier and s.statut = 'OUVERTE' order by s.id desc")
    List<SessionCaisse> ouvertes(@Param("caissier") Long caissier);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from SessionCaisse s where s.id = :id")
    Optional<SessionCaisse> verrouiller(@Param("id") Long id);

    Optional<SessionCaisse> findFirstByCaissierIdAndStatutNotOrderByIdDesc(Long caissierId, SessionCaisse.Statut statut);

    @Query("select s from SessionCaisse s where s.ouverteLe >= :debut and s.ouverteLe < :fin and (:caissier is null or s.caissierId = :caissier) order by s.id desc")
    List<SessionCaisse> periode(@Param("debut") Instant debut, @Param("fin") Instant fin, @Param("caissier") Long caissier);

    @Query("select r from RecuCaisse r where r.sessionId = :session order by r.id")
    List<RecuCaisse> recus(@Param("session") Long session);

    /** Règlements de factures de visite saisis directement (hors reçu de caisse centrale) par ce caissier. */
    @Query("select r from ReglementFacture r where r.caissierId = :caissier and r.annuleLe is null and r.datePaiement >= :debut and r.datePaiement < :fin")
    List<Gestion.Clinique.Samake.Model.ReglementFacture> reglementsDirects(@Param("caissier") Long caissier, @Param("debut") Instant debut, @Param("fin") Instant fin);

    /** Dépenses payées en espèces par ce caissier : elles sortent du tiroir. */
    @Query("select coalesce(sum(d.montant), 0) from Depense d where d.payePar = :caissier and d.modePaiement = Gestion.Clinique.Samake.Depense.Depense.ModePaiement.ESPECES and d.annuleLe is null and d.payeLe >= :debut and d.payeLe < :fin")
    long sortiesEspeces(@Param("caissier") Long caissier, @Param("debut") Instant debut, @Param("fin") Instant fin);
}
