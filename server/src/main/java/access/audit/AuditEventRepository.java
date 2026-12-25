package access.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

@Repository
public interface AuditEventRepository extends JpaRepository<AuditEvent, Long> {

    //The query is either null or a lowercase "%term%" pattern
    @Query("""
            SELECT e FROM audit_events e
            WHERE e.organizationId = :organizationId AND e.createdAt >= :from AND e.createdAt < :to
              AND (:actorId IS NULL OR e.actorUserId = :actorId)
              AND e.category IN :categories
              AND (:query IS NULL OR LOWER(e.targetName) LIKE :query OR LOWER(e.actorName) LIKE :query)
            ORDER BY e.createdAt DESC, e.id DESC
            """)
    Page<AuditEvent> search(@Param("organizationId") Long organizationId,
                            @Param("from") Instant from,
                            @Param("to") Instant to,
                            @Param("actorId") Long actorId,
                            @Param("categories") Collection<AuditCategory> categories,
                            @Param("query") String query,
                            Pageable pageable);

    @Query("""
            SELECT e.category, COUNT(e) FROM audit_events e
            WHERE e.organizationId = :organizationId AND e.createdAt >= :from AND e.createdAt < :to
              AND (:actorId IS NULL OR e.actorUserId = :actorId)
            GROUP BY e.category
            """)
    List<Object[]> countByCategory(@Param("organizationId") Long organizationId,
                                   @Param("from") Instant from,
                                   @Param("to") Instant to,
                                   @Param("actorId") Long actorId);

    List<AuditEvent> findByOrganizationIdAndStatus(Long organizationId, AuditStatus status);

    long countByOrganizationIdAndStatus(Long organizationId, AuditStatus status);

    //Only the first caller moves an event out of PENDING, so a follow-up event is written exactly once
    @Modifying
    @Query("UPDATE audit_events e SET e.status = :status, e.resolvedAt = :resolvedAt WHERE e.id = :id AND e.status = access.audit.AuditStatus.PENDING")
    int resolve(@Param("id") Long id, @Param("status") AuditStatus status, @Param("resolvedAt") Instant resolvedAt);

    @Modifying
    @Query(value = "DELETE FROM audit_events WHERE organization_id = ?1 AND created_at < ?2 LIMIT 1000", nativeQuery = true)
    int purge(Long organizationId, Instant before);

    //Only the actors with events matching the filters. Names are denormalised, so the latest one per actor is used
    @Query("""
            SELECT e.actorUserId, e.actorName FROM audit_events e
            WHERE e.id IN (
                SELECT MAX(m.id) FROM audit_events m
                WHERE m.organizationId = :organizationId AND m.createdAt >= :from AND m.createdAt < :to
                  AND m.actorUserId IS NOT NULL
                  AND m.category IN :categories
                  AND (:query IS NULL OR LOWER(m.targetName) LIKE :query OR LOWER(m.actorName) LIKE :query)
                GROUP BY m.actorUserId)
            ORDER BY e.actorName
            """)
    List<Object[]> actors(@Param("organizationId") Long organizationId,
                          @Param("from") Instant from,
                          @Param("to") Instant to,
                          @Param("categories") Collection<AuditCategory> categories,
                          @Param("query") String query);

}
