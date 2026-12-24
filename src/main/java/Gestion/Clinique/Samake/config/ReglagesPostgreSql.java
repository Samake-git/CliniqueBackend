package Gestion.Clinique.Samake.config;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.stereotype.Component;

/**
 * Réglages posés sur chaque connexion PostgreSQL, quel que soit le serveur.
 * <ul>
 * <li>Un compte peut être un patient, un médecin, un administrateur… : lire une consultation joint une dizaine de tables. Au-delà
 * de huit, PostgreSQL suit l'ordre écrit et relit tous les patients de la structure ; jusqu'à douze, il passe par les index.</li>
 * <li>La compilation à la volée (jit) coûte plus qu'elle ne rapporte sur des lectures courtes.</li>
 * <li>Le disque est un SSD : une lecture par index y coûte à peine plus qu'une lecture à la suite.</li>
 * <li>Une lecture n'occupe qu'un processeur : les autres restent aux autres postes, et la mémoire partagée d'un conteneur (64 Mo)
 * ne peut pas déborder.</li>
 * </ul>
 * Une option écrite dans l'adresse de la base l'emporte.
 */
@Component
class ReglagesPostgreSql implements BeanPostProcessor {
    static final String OPTIONS = "-c join_collapse_limit=12 -c from_collapse_limit=12 -c jit=off -c random_page_cost=1.1"
            + " -c max_parallel_workers_per_gather=0";

    @Override
    public Object postProcessBeforeInitialization(Object bean, String nom) {
        if (bean instanceof HikariDataSource source && source.getJdbcUrl() != null && source.getJdbcUrl().startsWith("jdbc:postgresql:")) {
            source.addDataSourceProperty("options", OPTIONS);
        }
        return bean;
    }
}
