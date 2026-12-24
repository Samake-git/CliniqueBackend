package Gestion.Clinique.Samake.Numerotation;

import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.generator.BeforeExecutionGenerator;
import org.hibernate.generator.EventType;
import org.hibernate.generator.EventTypeSets;
import org.hibernate.generator.GeneratorCreationContext;

import java.lang.reflect.Member;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.EnumSet;

/**
 * Donne le numéro suivant de la structure dans la transaction de l'enregistrement. La ligne du compteur reste verrouillée
 * jusqu'à la fin : deux postes ne reçoivent jamais le même numéro, et un enregistrement annulé rend le sien.
 */
public class GenerateurNumero implements BeforeExecutionGenerator {
    private final GenreNumero genre;

    public GenerateurNumero(NumeroStructure annotation, Member membre, GeneratorCreationContext contexte) { this.genre = annotation.value(); }

    @Override
    public Object generate(SharedSessionContractImplementor session, Object entite, Object valeur, EventType evenement) {
        long structure = ((Number) session.getTenantIdentifierValue()).longValue();
        int annee = entite instanceof NumeroAnnuel a ? a.anneeNumero() : 0;
        return session.doReturningWork(connexion -> suivant(connexion, structure, annee));
    }

    /** Que des nombres et un nom d'énumération : rien ne vient de l'utilisateur dans ces requêtes. */
    private long suivant(Connection connexion, long structure, int annee) throws SQLException {
        String cle = " where tenant_id = " + structure + " and genre = '" + genre.name() + "' and annee = " + annee;
        String avancer = "update compteur_numero set dernier = dernier + 1" + cle;
        try (Statement sql = connexion.createStatement()) {
            if (sql.executeUpdate(avancer) == 0) {
                String valeurs = structure + ", '" + genre.name() + "', " + annee + ", 0";
                String creer = "insert into compteur_numero (tenant_id, genre, annee, dernier) ";
                boolean postgres = connexion.getMetaData().getDatabaseProductName().toLowerCase(java.util.Locale.ROOT).contains("postgres");
                // Deux premiers enregistrements au même instant : un seul crée le compteur, l'autre attend puis continue.
                sql.executeUpdate(postgres ? creer + "values (" + valeurs + ") on conflict do nothing" : creer + "values (" + valeurs + ")");
                sql.executeUpdate(avancer);
            }
            try (var lu = sql.executeQuery("select dernier from compteur_numero" + cle)) {
                if (!lu.next()) throw new SQLException("Compteur de numéros introuvable : " + genre);
                return lu.getLong(1);
            }
        }
    }

    @Override
    public EnumSet<EventType> getEventTypes() { return EventTypeSets.INSERT_ONLY; }
}
