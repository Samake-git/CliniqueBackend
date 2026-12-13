package Gestion.Clinique.Samake.Caisse;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TarifActeRepository extends JpaRepository<TarifActe, Long> {
    Optional<TarifActe> findByActe(ActeTarife acte);
}
