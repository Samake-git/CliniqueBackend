package Gestion.Clinique.Samake.Soins;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface ConsigneSoinRepository extends JpaRepository<ConsigneSoin, Long> {
    /**
     * À suivre : les urgentes d'abord, puis la plus ancienne ; celles faites récemment restent visibles à la fin, et le médecin
     * garde sous les yeux les siennes tant qu'il n'a pas lu la réponse de l'équipe.
     */
    @Query("select c from ConsigneSoin c join fetch c.patient left join fetch c.sejour where c.etat in :etats"
            + " or (c.etat = :faite and (c.faiteLe >= :depuis or (c.auteur = :lecteur and exists (select 1 from ConsigneSoinMessage m"
            + " where m.consigne = c and m.duMedecin = false and m.luLe is null)))) order by c.urgente desc, c.creeLe asc, c.id asc")
    List<ConsigneSoin> aSuivre(@Param("etats") Collection<ConsigneSoin.Etat> etats, @Param("faite") ConsigneSoin.Etat faite,
                               @Param("depuis") Instant depuis, @Param("lecteur") Long lecteur, Pageable page);

    @Query("select c from ConsigneSoin c join fetch c.patient left join fetch c.sejour where c.patient.id = :patient order by c.creeLe desc, c.id desc")
    List<ConsigneSoin> duPatient(@Param("patient") Long patient, Pageable page);
}
