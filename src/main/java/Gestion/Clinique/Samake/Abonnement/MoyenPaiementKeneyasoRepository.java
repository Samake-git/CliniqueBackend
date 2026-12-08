package Gestion.Clinique.Samake.Abonnement;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MoyenPaiementKeneyasoRepository extends JpaRepository<MoyenPaiementKeneyaso, Long> {
    List<MoyenPaiementKeneyaso> findAllByOrderByOrdreAscIdAsc();
    List<MoyenPaiementKeneyaso> findByActifTrueOrderByOrdreAscIdAsc();
}
