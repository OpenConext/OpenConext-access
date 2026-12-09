import {isEmpty} from "./Utils.js";

const createIdPOption = (locale, idp) => {
    const metaData = idp.data.metaDataFields;
    const name = locale === "en" ? metaData["name:en"] : metaData["name:nl"] || metaData["name:en"];
    const organization = locale === "en" ? metaData["OrganizationName:en"] : metaData["OrganizationName:nl"] || metaData["OrganizationName:en"];
    return {label: `${name} (${organization})`, value: idp.data.entityid}
}

export const identityProviderOption = (identityProviders, entityId, locale) => {
    const idp = identityProviders.find(entity => entity.data.entityid === entityId);
    return isEmpty(idp) ? null : createIdPOption(locale, idp);
}

export const identityProviderOptions = (identityProviders, locale) => {
    return identityProviders.map(idp => createIdPOption(locale, idp))
}

export const providerOrganizationName = (locale, provider) => {
    const metaData = provider.data.metaDataFields;
    const orgName = (locale === "en" ? metaData["OrganizationName:en"] : metaData["OrganizationName:nl"] || metaData["OrganizationName:en"]);
    if (!isEmpty(orgName)) {
        return orgName;
    }
    const name = providerName(locale, provider);
    if (!isEmpty(name)) {
        return name;
    }
    return "";
}

export const providerName = (locale, provider) => {
    const metaData = provider.data.metaDataFields;
    const name = ( locale === "en" ? metaData["name:en"] : metaData["name:nl"] || metaData["name:en"]);
    return name || "";
}

export const providerDescription = (locale, provider) => {
    const metaData = provider.data.metaDataFields;
    const description = ( locale === "en" ? metaData["description:en"] : metaData["description:nl"] || metaData["description:en"]);
    return description || "";
}

export const isAccessRoleReady = provider => {
    //If not enabled, then all sources are the IdP
    const isMemberOfArpArray = provider.data?.arp?.attributes?.["urn:mace:dir:attribute-def:isMemberOf"];
    return provider.data.arp?.enabled === true &&
        !isEmpty(isMemberOfArpArray) && ["voot", "invite"].includes(isMemberOfArpArray[0].source);
}

export const PROTOCOLS = {
    OIDC10_RP: "oidc10_rp", SAML20_SP: "saml20_sp", OAUTH20_RS: "oauth20_rs",

}

export const CONNECTION_STATUSES = {
    OPEN: "OPEN",
    COMPLETE: "COMPLETE",
    PENDING_PROD: "PENDING_PROD",
    PROD_READY: "PROD_READY",
}

// Maps the derived connection-status string (see renderApplicationStatus / the
// connections status column) to a Badge variant. Colors follow one logic:
//  - outline (white): the user is still working on it
//  - info (blue): waiting for SURF, nothing is expected from the user
//  - success (green): live
//  - warning / danger: only when an actual warning or action is needed
export const CONNECTION_STATUS_BADGE_VARIANTS = {
    open: "outline",
    in_progress: "outline",
    multiple_connections: "outline",
    complete: "outline",
    prod_ready: "success",
    ready_for_prod: "outline",
    pending_prod: "info",
    open_change_requests: "info",
    no_connections: "outline",
}

export const APPLICATION_STATUSES = {
    OPEN: "OPEN",
    COMPLETE: "COMPLETE"
}

export const ORGANIZATION_STATUSES = {
    PENDING_APPROVAL: "PENDING_APPROVAL",
    APPROVED: "APPROVED",
    DISAPPROVED: "DISAPPROVED"
}

export const STATE = {
    testaccepted: "testaccepted", prodaccepted: "prodaccepted"
}

export const CHANGE_REQUEST_TYPE = {
    PRODUCTION_STATUS_REQUEST: "ProductionStatusRequest",
    LINK_REQUEST: "LinkRequest",
    UNLINK_REQUEST:"UnlinkRequest",
    CHANGE:"Change",
    LINK_INVITE:"LinkInvite",
    UNLINK_INVITE: "UnlinkInvite"
}

export const APPLICATION_LINKS = [
    {
        locale: "applicationDetail.website",
        metaData:"OrganizationURL",
        languageProperty: true
    },
    {
        locale: "applicationDetail.loginPage",
        metaData:"coin:login_url",
        languageProperty: false
    },
    {
        locale: "applicationDetail.applicationPage",
        metaData:"coin:application_url",
        languageProperty: false
    },
    {
        locale: "applicationDetail.support",
        metaData:"url",
        languageProperty: true
    },
    {
        locale: "applicationDetail.terms",
        metaData:"coin:eula",
        languageProperty: false
    },
    {
        locale: "applicationDetail.registrationPolicy",
        metaData:"mdrpi:RegistrationPolicy",
        languageProperty: true
    },
    {
        locale: "applicationDetail.privacyStatement",
        metaData:"mdui:PrivacyStatementURL",
        languageProperty: true
    },
]

export const REFUSED_TO_SIGN = "refused to sign";

export const refusedToSign = metaData => (metaData["coin:contractual_base"] || "").toLowerCase() === REFUSED_TO_SIGN;

//Mirrors IdentityProviderController#connect: refused to sign always requires a change request, even in a test environment
export const connectWithoutInteraction = (metaData, user, testEnvironment = false) => {
    if (refusedToSign(metaData)) {
        return false;
    }
    const connectOption = metaData["coin:dashboard_connect_option"] || "connect_with_interaction";
    const sameInstitution = !isEmpty(metaData["coin:institution_guid"]) &&
        metaData["coin:institution_guid"] === user?.identityProvider?.data?.metaDataFields["coin:institution_guid"];
    return connectOption !== "connect_with_interaction" || sameInstitution || testEnvironment;
}

export const CONSENT = {
    no_consent: "no_consent",
    default_consent: "default_consent"
}

export const STEPUP_LEVELS = {
    loa1_5: "http://test2.surfconext.nl/assurance/loa1.5",
    loa2:   "http://test2.surfconext.nl/assurance/loa2",
    loa3:   "http://test2.surfconext.nl/assurance/loa3",
};

export const MFA_LEVELS = {
    multipleauthn:               "http://schemas.microsoft.com/claims/multipleauthn",
    mfa:                         "https://refeds.org/profile/mfa",
    iapMedium:                   "https://refeds.org/assurance/IAP/medium",
    iapHigh:                     "https://refeds.org/assurance/IAP/high",
    iapMediumMfa:                "https://refeds.org/assurance/IAP/medium/mfa",
    iapHighMfa:                  "https://refeds.org/assurance/IAP/high/mfa",
    mobileOneFactorContract:     "urn:oasis:names:tc:SAML:2.0:ac:classes:MobileOneFactorContract",
    mobileOneFactorUnregistered: "urn:oasis:names:tc:SAML:2.0:ac:classes:MobileOneFactorUnregistered",
    password:                    "urn:oasis:names:tc:SAML:2.0:ac:classes:Password",
    transparentAuthnContext:     "transparent_authn_context",
    linkedInstitution:           "https://eduid.nl/trust/linked-institution",
    validateNames:               "https://eduid.nl/trust/validate-names",
    validateNamesExternal:       "https://eduid.nl/trust/validate-names-external",
    affiliationStudent:          "https://eduid.nl/trust/affiliation-student",
};

//The link and unlink requests of the organization that are not yet processed, as lists of entityIds
export const openChangeRequestEntityIds = organization => {
    const entityIds = (requestType, pathUpdateType) => (organization?.changeRequests || [])
        .filter(changeRequest => changeRequest.requestType === requestType && changeRequest.pathUpdateType === pathUpdateType)
        .map(changeRequest => changeRequest.pathUpdates?.allowedEntities?.name)
        .filter(Boolean);
    return {
        openConnectionRequests: entityIds(CHANGE_REQUEST_TYPE.LINK_REQUEST, "ADDITION"),
        pendingDisconnects: entityIds(CHANGE_REQUEST_TYPE.UNLINK_REQUEST, "REMOVAL")
    };
}

//Scope the service providers on the allowed-entities of the IdP of the organization. The accessible (enabled) apps
//are those connected to the IdP, the catalogue contains the others. Shared by the overviews and the counts on the home page
export const scopeServiceProviders = (serviceProviders, organization, accessible) => {
    const {openConnectionRequests} = openChangeRequestEntityIds(organization);
    const allowedEntities = (organization?.identityProvider?.data?.allowedEntities || []).map(entity => entity.name);
    if (accessible) {
        const allowedAll = organization?.identityProvider?.data?.allowedall || false;
        return serviceProviders.filter(entity => allowedAll || allowedEntities.includes(entity.data.entityid) || openConnectionRequests.includes(entity.data.entityid));
    }
    //In the case of eduID / external user, we don't have an identityProvider
    return serviceProviders.filter(entity => !allowedEntities.includes(entity.data.entityid) && !openConnectionRequests.includes(entity.data.entityid));
}
