import I18n from "../locale/I18n";
import {useAppStore} from "../stores/AppStore";
import {paginationQueryParams} from "../utils/Pagination.js";
import {isEmpty} from "../utils/Utils.js";

//Internal API
function validateResponse(showErrorDialog) {
    return res => {
        if (!res.ok) {
            if (res.type === "opaqueredirect") {
                setTimeout(() => window.location.reload(true), 100);
                return res;
            }
            const error = new Error(res.statusText);
            error.response = res;
            if (showErrorDialog && res.status === 401) {
                window.location.reload(true);
                return;
            }
            if (showErrorDialog) {
                setTimeout(() => {
                    throw error;
                }, 250);
            }
            throw error;
        }
        return res;
    };
}

function validFetch(path, options, headers = {}, showErrorDialog = true) {

    const contentHeaders = {
        "Accept": "application/json",
        "Content-Type": "application/json",
        "Accept-Language": I18n.locale,
        "X-CSRF-TOKEN": useAppStore.getState().csrfToken,
        ...headers
    };
    const impersonator = useAppStore.getState().impersonator;
    if (impersonator) {
        contentHeaders["X-IMPERSONATE-ID"] = useAppStore.getState().user.id.toString();
    }
    const fetchOptions = Object.assign({}, {headers: contentHeaders}, options, {
        credentials: "same-origin",
        redirect: "manual",
        changeOrigin: false,
    });
    return fetch(path, fetchOptions).then(validateResponse(showErrorDialog))

}

function fetchJson(path, options = {}, headers = {}, showErrorDialog = true) {
    return validFetch(path, options, headers, showErrorDialog)
        .then(res => res.json());
}

function postPutJson(path, body, method, showErrorDialog = true) {
    const jsonBody = JSON.stringify(body);
    return fetchJson(path, {method: method, body: jsonBody}, {}, showErrorDialog);
}

function fetchDelete(path) {
    return validFetch(path, {method: "delete"});
}

//Base
export function configuration() {
    return fetchJson("/api/v1/users/config");
}

export function csrf() {
    return fetchJson("/api/v1/csrf", {}, {}, false);
}

export function changelog() {
    return fetchJson("/api/v1/changelog");
}

export function info() {
    return fetchJson("/internal/info");
}

//The menu model (the names of the menu items the user is allowed to see) is owned by the server
export function menu(organizationId) {
    const query = isEmpty(organizationId) ? "" : `?organizationId=${encodeURIComponent(organizationId)}`;
    return fetchJson(`/api/v1/menu${query}`, {}, {}, false);
}

//Users
export function me() {
    return fetchJson("/api/v1/users/me", {}, {}, false);
}

export function deleteUser() {
    return fetchDelete("/api/v1/users");
}


export function logout() {
    return fetchJson("/api/v1/users/logout");
}

export function searchUsers(pagination = {}) {
    const queryPart = paginationQueryParams(pagination, {})
    return fetchJson(`/api/v1/users/search?${queryPart}`);
}

export function feedback(message) {
    return postPutJson("/api/v1/users/feedback", {message: message}, "POST");
}

export function sendFeedback(formData) {
    return postPutJson("/api/v1/feedback", formData, "POST");
}

//Audit log

export function auditLog(organizationId, {from, to, actorId, category, query, pageNumber = 0, pageSize = 25} = {}) {
    const params = new URLSearchParams({organizationId, pageNumber, pageSize});
    //More categories can be selected at once, an empty selection means all categories
    Object.entries({from, to, actorId, category: Array.isArray(category) ? category.join(",") : category, query})
        .filter(([, value]) => !isEmpty(value))
        .forEach(([key, value]) => params.set(key, value));
    return fetchJson(`/api/v1/audit-log?${params.toString()}`);
}

export function auditLogSummary(organizationId, {from, to, actorId} = {}) {
    const params = new URLSearchParams({organizationId});
    Object.entries({from, to, actorId}).filter(([, value]) => !isEmpty(value)).forEach(([key, value]) => params.set(key, value));
    return fetchJson(`/api/v1/audit-log/summary?${params.toString()}`);
}

export function auditLogTasks(organizationId) {
    return fetchJson(`/api/v1/audit-log/tasks?organizationId=${organizationId}`);
}

export function auditLogActors(organizationId, {from, to, category, query} = {}) {
    const params = new URLSearchParams({organizationId});
    Object.entries({from, to, category: Array.isArray(category) ? category.join(",") : category, query})
        .filter(([, value]) => !isEmpty(value))
        .forEach(([key, value]) => params.set(key, value));
    return fetchJson(`/api/v1/audit-log/actors?${params.toString()}`);
}

//Organizations

//attributePaths = {"organizationMemberships.user", "invitations.invitee", "joinRequests.user"}
export function organizationUserManagementById(id) {
    return fetchJson(`/api/v1/organizations/details/${id}`);
}

//attributePaths = {"applications.connections"}
export function organizationApplicationsById(id) {
    return fetchJson(`/api/v1/organizations/applications/${id}`);
}

//no extra attributes, but with the metadata from manage (if internal organization)
export function organizationMineById(id) {
    return fetchJson(`/api/v1/organizations/mine/${id}`);
}

//attributePaths = {"organizationMemberships.user"}
export function organizationUsersById(id) {
    return fetchJson(`/api/v1/organizations/users/${id}`);
}

//no extra relations fetched, just plain attributes
export function organizationLightById(id) {
    return fetchJson(`/api/v1/organizations/light/${id}`);
}

export function organizationsLight() {
    return fetchJson("/api/v1/organizations/all");
}

export function searchOrganizations(pagination = {}) {
    const queryPart = paginationQueryParams(pagination, {})
    return fetchJson(`/api/v1/organizations/search?${queryPart}`);
}

//Invite sends users to the landing page with the GUID of the institution of their roles
export function searchOrganizationsLandingPageByGuid(organizationGuid) {
    return fetchJson(`/api/v1/organizations/search-landing-guid?organizationGuid=${encodeURIComponent(organizationGuid)}`);
}

export function searchOrganizationsLandingPage(query) {
    return fetchJson(`/api/v1/organizations/search-landing?query=${encodeURIComponent(query)}`);
}

export function pendingApprovalOrganizations() {
    return fetchJson("/api/v1/organizations/status/pending");
}

export function deleteOrganizationById(organizationId) {
    return fetchDelete(`/api/v1/organizations/${organizationId}`);
}

export function organizationForInvitationById(id) {
    return fetchJson(`/api/v1/organizations/invitation/${id}`);
}

export function newOrganization(organization) {
    return postPutJson("/api/v1/organizations", organization, "POST");
}

export function updateOrganizationStatus(organizationId, newStatus) {
    return postPutJson(`/api/v1/organizations/status/${organizationId}/${newStatus}`, {}, "PUT");
}

export function updateOrganizationName(organizationId, newName) {
    return postPutJson("/api/v1/organizations", {id: organizationId, name: newName}, "PUT");
}

export function updateOrganizationMetaData(organizationId, metaData) {
    return postPutJson(`/api/v1/organizations/metadata/${organizationId}`, metaData, "PUT");
}

export function identityProvidersByUsedConnectionsForOrganization(organizationId) {
    return fetchJson(`/api/v1/organizations/identity-providers-allowed-connections/${organizationId}`);
}

export function organizationAdminByOrganizationId(organizationId) {
    return fetchJson(`/api/v1/organizations/admin-email/${organizationId}`);
}

//JoinRequest
export function newJoinRequest(joinRequest) {
    return postPutJson("/api/v1/join/", joinRequest, "POST");
}

export function approvalJoinRequest(joinRequestId, approved, authority) {
    const body = {joinRequestId, approved, authority};
    return postPutJson("/api/v1/join/approval", body, "PUT");
}

//Application
export function getApplicationById(applicationId) {
    return fetchJson(`/api/v1/applications/${applicationId}`);
}

export function deleteApplicationById(applicationId) {
    return fetchDelete(`/api/v1/applications/${applicationId}`);
}

export function newApplication(application) {
    return postPutJson("/api/v1/applications", application, "POST");
}

export function updateApplication(application) {
    return postPutJson("/api/v1/applications", application, "PUT");
}

export function applicationNameExists(name, organizationId, applicationId) {
    const body = {name: name, organizationId: organizationId, applicationId: applicationId};
    return postPutJson("/api/v1/applications/name-exists", body, "POST");
}

export function migrateApplication(applicationId, newOrganizationId) {
    const body = {applicationId: applicationId, newOrganizationId: newOrganizationId}
    return postPutJson("/api/v1/applications/migrate", body, "PUT");
}

export function importEntity(serviceProvider, organizationId, applicationId) {
    const body = {applicationId: applicationId, organizationId: organizationId, serviceProvider: serviceProvider}
    return postPutJson("/api/v1/applications/import", body, "POST");
}

export function identityProvidersByUsedConnectionsForApplication(applicationId) {
    return fetchJson(`/api/v1/applications/identity-providers-allowed-connections/${applicationId}`);
}

export function allAplicationsByOrganisationLight(organizationId) {
    return fetchJson(`/api/v1/applications/all/light/${organizationId}`);
}

export function applicationsCountByOrganization(organizationId) {
    return fetchJson(`/api/v1/applications/count/${organizationId}`);
}

export function allAplicationsLight() {
    return fetchJson(`/api/v1/applications/all`);
}

//Application memberships
export function deleteApplicationMembershipById(applicationMembership) {
    return fetchDelete(`/api/v1/application_memberships/${applicationMembership.id}`);
}

export function createApplicationMembership(organizationMembershipId, applicationId, organizationId) {
    const body = {organizationMembershipId, applicationId, organizationId}
    return postPutJson("/api/v1/application_memberships", body, "POST");
}

//Manage
export function saveIdentityProviderConsent(consent) {
    return postPutJson("/api/v1/manage/update/consent", consent, "PUT");
}

export function saveIdentityProviderAssurance(assurance) {
    return postPutJson("/api/v1/manage/update/assurance", assurance, "PUT");
}

export function revokeChangeRequest(changeRequest) {
    return postPutJson("/api/v1/manage/reject-change-request", changeRequest, "PUT");
}

export function parseMedaData(xml) {
    return postPutJson("/api/v1/manage/parse", {xml: xml}, "POST");
}

export function parseMedaDataUrl(url) {
    return postPutJson("/api/v1/manage/parse", {url: url}, "POST");
}

export function getIdentityProviders() {
    return fetchJson(`/api/v1/manage/identity-providers`);
}

export function getIdentityProvidersActivatedBy(applicationId) {
    return fetchJson(`/api/v1/manage/identity-providers-activated-by/${applicationId}`);
}

export function getScopes() {
    return fetchJson(`/api/v1/manage/scopes`);
}

export function getServiceProvidersAllowed(organizationId) {
    return fetchJson(`/api/v1/manage/allowed-service-providers/${organizationId}`);
}

export function getPolicyByServiceProviderEntityId(entityId, organizationId) {
    return fetchJson(`/api/v1/manage/policies?entityId=${encodeURIComponent(entityId)}&organizationId=${organizationId}`);
}

export function getPolicyByIdentityProvider(organizationId) {
    return fetchJson(`/api/v1/manage/identity-provider/policies?organizationId=${organizationId}`);
}

export function uniqueEntityID(entityID) {
    return postPutJson(`/api/v1/manage/unique-entity-id`, {entityID: entityID}, "POST");
}

export function arp() {
    return fetchJson("/api/v1/manage/arp", {}, {}, false);
}

export function privacy() {
    return fetchJson("/api/v1/manage/privacy", {}, {}, false);
}

export function newPolicy(policy, organizationId) {
    return postPutJson(`/api/v1/manage/policies?organizationId=${organizationId}`, policy, "POST");
}

export function updatePolicy(policy, organizationId) {
    return postPutJson(`/api/v1/manage/policies?organizationId=${organizationId}`, policy, "PUT");
}

export function uniquePolicyName(name, organizationId) {
    return postPutJson(`/api/v1/manage/unique-policy-name?organizationId=${organizationId}`, {name: name}, "POST");
}

export function deletePolicy(policy, organizationId) {
    return fetchDelete(`/api/v1/manage/policies/${policy.id}?organizationId=${organizationId}`);
}

export function policiesByApplication(applicationId, connectionId = null) {
    const queryPart = connectionId ? `?connectionId=${connectionId}` : "";
    return fetchJson(`/api/v1/manage/policies/by-application/${applicationId}${queryPart}`);
}

export function allowedAttributes() {
    return fetchJson("/api/v1/manage/allowed-attributes", {}, {}, false);
}

export function autoCompleteEntities(query, entityType) {
    return fetchJson(`/api/v1/manage/autocomplete/${entityType}?query=${encodeURIComponent(query)}`);
}

//Connections
export function newConnection(connection) {
    return postPutJson("/api/v1/connections", connection, "POST");
}

export function updateConnection(connection) {
    return postPutJson("/api/v1/connections", connection, "PUT");
}

export function resetConnectionSecret(connectionId) {
    return postPutJson(`/api/v1/connections/reset-secret/${connectionId}`, {}, "PUT");
}

export function getConnectionById(connectionId) {
    return fetchJson(`/api/v1/connections/${connectionId}`);
}

export function getConnectionByManageIdentifiers(entityType, manageIdentifier) {
    return fetchJson(`/api/v1/connections/${entityType}/${manageIdentifier}`);
}

export function deleteConnectionById(connectionId) {
    return fetchDelete(`/api/v1/connections/${connectionId}`);
}

export function updateAndRequestConnectionProductionStatus(connection) {
    return postPutJson("/api/v1/connections/update-request-production-status", connection, "PUT");
}

export function identityProvidersByUsedConnection(connectionId) {
    return fetchJson(`/api/v1/connections/identity-providers-allowed-connections/${connectionId}`);
}

export function relyingPartiesByOrganization(organizationId) {
    return fetchJson(`/api/v1/connections/relying-parties/${organizationId}`);
}

//OrganizationMemberships
export function changeOrganizationMembershipById(organizationMembership, authority) {
    const body = {id: organizationMembership.id, authority: authority}
    return postPutJson("/api/v1/organization_memberships", body, "PUT");
}

export function organizationMembershipDetail(id) {
    return fetchJson(`/api/v1/organization_memberships/${id}`);
}

export function deleteOrganizationMembershipById(organizationMembership) {
    return fetchDelete(`/api/v1/organization_memberships/${organizationMembership.id}`);
}

//Invitations
export function createInvitation(invitation) {
    return postPutJson("/api/v1/invitations", invitation, "POST")
}

export function getInvitationByHash(hash) {
    return fetchJson(`/api/v1/invitations/hash?hash=${hash}`, {}, {}, false);
}

export function acceptInvitation(invitation) {
    const body = {hash: invitation.hash, invitationId: invitation.id}
    //showErrorDialog=false - the caller (Invitation.jsx) shows a dedicated flash message instead, since a
    //rejection here (e.g. wrong account) is an expected outcome the user needs to understand, not a generic error
    return postPutJson("/api/v1/invitations/accept", body, "PUT", false)
}

export function resendInvitation(invitation) {
    return postPutJson(`/api/v1/invitations/resend/${invitation.id}`, {}, "PUT")
}

export function deleteInvitation(invitation) {
    return fetchDelete(`/api/v1/invitations/${invitation.id}`)
}

export function deleteAllInvitations(organization) {
    return fetchDelete(`/api/v1/invitations/delete/all/${organization.id}`)
}

//IdentityProvider
export function connectServiceProviderToIdentityProvider(applicationManageIdentifier, entityType, idpManageIdentifier, message) {
    const body = {
        applicationManageIdentifier: applicationManageIdentifier,
        entityType: entityType,
        idpManageIdentifier: idpManageIdentifier,
        message
    };
    return postPutJson("/api/v1/idp/connect", body, "PUT")
}

export function disconnectServiceProviderToIdentityProvider(applicationManageIdentifier, entityType, idpManageIdentifier, message) {
    const body = {
        applicationManageIdentifier: applicationManageIdentifier,
        entityType: entityType,
        idpManageIdentifier: idpManageIdentifier,
        message
    };
    return postPutJson("/api/v1/idp/disconnect", body, "PUT")
}

export function cancelServiceProviderConnectionRequest(applicationManageIdentifier, entityType, idpManageIdentifier, message) {
    const body = {
        applicationManageIdentifier: applicationManageIdentifier,
        entityType: entityType,
        idpManageIdentifier: idpManageIdentifier,
        message
    };
    return postPutJson("/api/v1/idp/cancel-connection-request", body, "PUT")
}

export function cancelServiceProviderDisconnectionRequest(applicationManageIdentifier, entityType, idpManageIdentifier, message) {
    const body = {
        applicationManageIdentifier: applicationManageIdentifier,
        entityType: entityType,
        idpManageIdentifier: idpManageIdentifier,
        message
    };
    return postPutJson("/api/v1/idp/cancel-disconnection-request", body, "PUT")
}

//External Invite Proxy
export function inviteRoles(organizationGUID, applicationManageId) {
    return fetchJson(`/api/v1/invite/roles/${organizationGUID}/${applicationManageId}`);
}

export function rolesSummary(organizationId) {
    //No error dialog: without Invite the policy form just has no role options
    return fetchJson(`/api/v1/invite/roles-summary?organizationId=${organizationId}`, {}, {}, false);
}

export function myRoles() {
    return fetchJson("/api/v1/invite/roles-mine");
}

//Public
export function publicIdentityProviders() {
    return fetchJson("/api/v1/public/identity-providers");
}

export function publicServiceProviders(manageIdentifier = null) {
    const query = isEmpty(manageIdentifier) ? "" : `?manageIdentifier=${manageIdentifier}`;
    return fetchJson(`/api/v1/public/service-providers${query}`);
}

export function publicServiceProviderByDetail(type, identifier) {
    return fetchJson(`/api/v1/public/service-provider-detail/${type}/${identifier}`);
}

//Stats
export function loginTimeFrame(from, to, scale, spEntityId, idpEntityId, includeUnique = true) {
    const sp = !isEmpty(spEntityId) ? `&spEntityId=${encodeURIComponent(spEntityId)}` : ''
    const idp = !isEmpty(idpEntityId) ? `&idpEntityId=${encodeURIComponent(idpEntityId)}` : ''
    return fetchJson(`/api/v1/stats/loginTimeFrame?from=${from}&to=${to}&scale=${scale}&includeUnique=${includeUnique}${sp}${idp}`)
}

export function loginAggregated(period, spEntityId, idpEntityId, groupBy) {
    const sp = !isEmpty(spEntityId) ? `&spEntityId=${encodeURIComponent(spEntityId)}` : ''
    const idp = !isEmpty(idpEntityId) ? `&idpEntityId=${encodeURIComponent(idpEntityId)}` : ''
    const gb = !isEmpty(groupBy) ? `&groupBy=${groupBy}` : ''
    return fetchJson(`/api/v1/stats/loginAggregated?period=${period}${sp}${idp}${gb}`)
}

export function uniqueLoginCount(from, to, spEntityId, idpEntityId) {
    const idp = !isEmpty(idpEntityId) ? `&idpEntityId=${encodeURIComponent(idpEntityId)}` : ''
    return fetchJson(`/api/v1/stats/uniqueLoginCount?from=${from}&to=${to}&spEntityId=${encodeURIComponent(spEntityId)}${idp}`)
}

//Contract
export function signContract(organizationId, contract) {
    return postPutJson(`/api/v1/contracts/${organizationId}`, contract, "PUT");
}

export function contractByOrganization(organizationId) {
    return fetchJson(`/api/v1/contracts/${organizationId}`);
}

export function createContractForOrganization(organizationId, contract) {
    return postPutJson(`/api/v1/contracts/${organizationId}`, contract, "POST");
}

export function updateContractForOrganization(organizationId, contract) {
    return postPutJson(`/api/v1/contracts/${organizationId}`, contract, "PUT");
}

export function unsignedContracts() {
    return fetchJson("/api/v1/contracts/unsigned");
}

//Monitoring
export function monitoring(period = 60) {
    return fetchJson(`/api/v1/monitoring?period=${period}`);
}

//System
export function cronCleanup() {
    return fetchJson("/api/v1/system/cron/cleanup");
}

export function demoSeed() {
    return postPutJson("/api/v1/system/seed/demo", {}, "POST");
}
