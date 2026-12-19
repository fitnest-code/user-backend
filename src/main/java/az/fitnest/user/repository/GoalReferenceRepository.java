package az.fitnest.user.repository;

import az.fitnest.user.model.entity.GoalReference;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface GoalReferenceRepository extends JpaRepository<GoalReference, String> {
    List<GoalReference> findAllByOrderByGoalCodeAsc();

    // Title as the caller sees it (translation for :lang when non-blank, else base AZ title) or code, folded
    // like SearchText. Pass lang "-" for AZ (no translation rows). :pattern comes from SearchText.likePattern.
    String SEARCH_WHERE = " WHERE translate(lower(coalesce(nullif(trim((select t.fieldValue from Translation t "
            + "where t.entityType = 'GoalReference' and t.entityId = g.goalCode and t.languageCode = :lang "
            + "and t.fieldName = 'title')), ''), g.title, '')), 'ıəöüşçğİ', 'ieouscgi') like :pattern escape '\\' "
            + "OR translate(lower(g.goalCode), 'ıəöüşçğİ', 'ieouscgi') like :pattern escape '\\'";

    @Query(value = "SELECT g FROM GoalReference g" + SEARCH_WHERE + " ORDER BY g.goalCode ASC",
            countQuery = "SELECT count(g) FROM GoalReference g" + SEARCH_WHERE)
    Page<GoalReference> search(@Param("pattern") String pattern, @Param("lang") String lang, Pageable pageable);

    boolean existsByImageUrlEndingWith(String path);
}
