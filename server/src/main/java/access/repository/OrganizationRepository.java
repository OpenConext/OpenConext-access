package access.repository;

import access.model.Organization;
import access.model.OrganizationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryRewriter;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public interface OrganizationRepository extends JpaRepository<Organization, Long>, QueryRewriter {

    List<Organization> findByNameContainingIgnoreCase(String name);

    Optional<Organization> findByManageIdentifier(String manageIdentifier);

    @EntityGraph(attributePaths = {"organizationMemberships.user"})
    List<Organization> findByStatus(OrganizationStatus status);

    @EntityGraph(attributePaths = {"organizationMemberships.user", "invitations.invitee", "joinRequests.user"})
    Optional<Organization> findUserManagementOrganizationById(Long id);

    @EntityGraph(attributePaths = {"applications.connections"})
    Optional<Organization> findApplicationsDetailsOrganizationById(Long id);

    @EntityGraph(attributePaths = {"applications"})
    Optional<Organization> findApplicationsOrganizationById(Long id);

    @EntityGraph(attributePaths = {"organizationMemberships.user", "organizationMemberships.applicationMemberships.application"})
    Optional<Organization> findUsersOfOrganizationById(Long id);

    @Modifying
    @Query(value = "DELETE FROM organizations WHERE id = ?1", nativeQuery = true)
    @Transactional(isolation = Isolation.SERIALIZABLE)
    void deleteOrganizationById(Long id);


    @Query(value = """
             SELECT org.id, org.name, org.status, org.created_at as createdAt,
                                org.manage_identifier as manageIdentifier,
                    (SELECT u.email FROM organization_memberships om JOIN users u ON u.id = om.user_id WHERE om.organization_id = org.id
                    AND om.authority = 'ADMIN' LIMIT 1) AS adminEmail
              FROM organizations org WHERE MATCH (name) against (?1  IN BOOLEAN MODE)
            """,
            countQuery = "SELECT count(*) FROM organizations WHERE MATCH (name) against (?1  IN BOOLEAN MODE)",
            queryRewriter = OrganizationRepository.class,
            nativeQuery = true)
    Page<Map<String, Object>> searchByPageWithKeyword(String keyWord, Pageable pageable);

    @Query(value = """
             SELECT org.id, org.name, org.status, org.created_at as createdAt,
                                org.manage_identifier as manageIdentifier,
                    (SELECT u.email FROM organization_memberships om JOIN users u ON u.id = om.user_id WHERE om.organization_id = org.id
                    AND om.authority = 'ADMIN' LIMIT 1) AS adminEmail
              FROM organizations org
            """,
            countQuery = "SELECT count(*) FROM organizations",
            queryRewriter = OrganizationRepository.class,
            nativeQuery = true)
    Page<Map<String, Object>> searchByPage(Pageable pageable);

    @Query(value = """
             SELECT org.id, org.name,
                (SELECT COUNT(*) FROM organization_memberships om WHERE om.organization_id = org.id) as memberCount,
                (SELECT COUNT(*) FROM applications a WHERE a.organization_id = org.id) as applicationCount
              FROM organizations org WHERE MATCH (name) against (?1  IN BOOLEAN MODE)
            """,
            nativeQuery = true)
    List<Map<String, Object>> searchWithKeyword(String keyWord);

    @Query(value = """
             SELECT org.id, org.name,
                (SELECT COUNT(*) FROM organization_memberships om WHERE om.organization_id = org.id) as memberCount,
                (SELECT COUNT(*) FROM applications a WHERE a.organization_id = org.id) as applicationCount
              FROM organizations org WHERE org.manage_identifier IN (?1) ORDER BY org.name
            """,
            nativeQuery = true)
    List<Map<String, Object>> findLandingByManageIdentifiers(Collection<String> manageIdentifiers);

    @Query(value = "SELECT org.id, org.name FROM organizations org", nativeQuery = true)
    List<Map<String, Object>> findAllLight();

    List<Organization> findByManageIdentifierIsNotNullAndManageIdentifierIsNot(String manageIdentifier);

    @EntityGraph(attributePaths = {"applications.connections"})
    List<Organization> findByManageIdentifierIsNullAndCreatedAtBefore(Instant cutoff);

    @Override
    default String rewrite(String query, Sort sort) {
        Sort.Order adminEmailSort = sort.getOrderFor("adminEmail");
        if (adminEmailSort != null) {
            //Spring cannot sort on aggregated columns
            return query.replace("order by org.adminEmail", "order by adminEmail");
        }
        return query;
    }

}
