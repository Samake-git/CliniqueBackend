package Gestion.Clinique.Samake.Model;


import jakarta.persistence.*;
import lombok.Data;

/**
 * Ancien sous-type de compte : les comptes du personnel sont de simples utilisateurs avec un rôle. Il n'est plus relié à la base,
 * car chaque lecture d'un compte ouvrait aussi sa table pour rien. La table et ses lignes sont gardées.
 */
@Data
public class TechnicienLaboratoire extends Utilisateur {
    // L'identifiant est celui d'Utilisateur (héritage JOINED) : le redéclarer ici laissait celui du parent vide.
    @ManyToOne
    @JoinColumn(name = "admin_id")
    private Admin admin;


}