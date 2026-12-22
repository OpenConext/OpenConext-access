import {
    AppWindowIcon as ScreenIcon,
    SquaresFourIcon as LaptopIcon,
    LinkIcon as ConnectedIcon,
    LockIcon as PolicyIcon,
    UserCircleCheckIcon as TeamIcon,
    FediverseLogoIcon as HierarchyIcon,
    BuildingIcon as LaptopFloatIcon,
    UserRectangleIcon as UserIcon,
    ChartLineIcon as StatsIcon,
    HouseIcon as HomeIcon,
    LifebuoyIcon as HeadPhonesIcon,
    ChatCenteredTextIcon as FeedbackIcon,
    ClipboardTextIcon as AuditIcon
} from "@phosphor-icons/react";
import I18n from "../locale/I18n";

export const mainMenuItems = {
    home: "home",
    users: "users",
    idp: "idp",
    yourApps: "yourApps",
    catalogue: "catalogue",
    policies: "policies",
    accessibleApps: "accessibleApps",
    invite: "invite",
    sram: "sram",
    serviceDesk: "serviceDesk",
    feedback: "feedback",
    statistics: "statistics",
    audit: "audit"
}

//The visibility of the menu items is decided by the server, see MenuService and GET /api/v1/menu

export const allMenuGroups = [
    {
        label: null,
        items: [
            {
                name: mainMenuItems.home,
                path: "/home",
                Logo: HomeIcon
            }
        ]
    },
    {
        label: "applications",
        items: [
            {
                name: mainMenuItems.yourApps,
                path: "/organization/organizationId",
                Logo: ScreenIcon
            },
            {
                name: mainMenuItems.catalogue,
                path: "/catalogue",
                Logo: LaptopIcon
            },
            {
                name: mainMenuItems.accessibleApps,
                path: "/accessible-apps",
                Logo: ConnectedIcon
            }
        ]
    },
    {
        label: "externalMaintenance",
        items: [
            {
                name: mainMenuItems.policies,
                path: "/rules/overview",
                Logo: PolicyIcon
            },
            {
                name: mainMenuItems.invite,
                path: "/external/invite",
                // Roles are managed in the Invite application, see SharedMenu
                externalConfigKey: "invite",
                externalSameTabConfigKey: "inviteSameTab",
                externalPath: "/roles/home/roles",
                Logo: TeamIcon
            },
            {
                name: mainMenuItems.sram,
                path: "/external/sram",
                Logo: HierarchyIcon
            }
        ]
    },
    {
        label: "organisation",
        items: [
            {
                name: mainMenuItems.idp,
                path: "/idp/organizationId",
                Logo: LaptopFloatIcon
            },
            {
                name: mainMenuItems.users,
                path: "/users/organizationId",
                Logo: UserIcon
            },
            {
                name: mainMenuItems.statistics,
                path: "/statistics",
                Logo: StatsIcon
            },
            {
                name: mainMenuItems.audit,
                path: "/audit-log",
                Logo: AuditIcon
            },
        ]
    },
    {
        label: null,
        className: "custom-group",
        items: [
            {
                name: mainMenuItems.feedback,
                path: "/feedback",
                Logo: FeedbackIcon
            },
        ]
    },
]

//The support item is not part of the sidebar, it is rendered in the header (top right). Visibility is decided by the server
export const supportMenuItem = {
    name: mainMenuItems.serviceDesk,
    path: "/external/serviceDesk",
    Logo: HeadPhonesIcon
};

//Same target as the roles menu item: SURF Invite in the same tab, or the page that opens it in a new tab
const inviteMenuItem = () => allMenuGroups.map(group => group.items).flat().find(item => item.name === mainMenuItems.invite);

//Invite is served under /roles. The configured url may still end with the old /home/roles, which Invite redirects
export const stripInvitePath = invite => invite.replace(/(\/roles)?\/home\/roles\/?$/, "").replace(/\/$/, "");

const inviteBaseUrl = config => {
    const invite = inviteMenuItem();
    return config?.[invite.externalConfigKey] && config[invite.externalSameTabConfigKey] ?
        stripInvitePath(config[invite.externalConfigKey]) : null;
}

//Invite runs on another domain and can't read our storage or cookies, so the current organization
//and the language travel in the url
export const withCrossAppParams = (href, organizationId) => {
    const params = new URLSearchParams();
    if (organizationId) {
        params.set("organizationId", organizationId);
    }
    if (I18n.locale) {
        params.set("lang", I18n.locale);
    }
    const query = params.toString();
    return query ? `${href}${href.includes("?") ? "&" : "?"}${query}` : href;
}

export const inviteRolesHref = (config, organizationId) => {
    const baseUrl = inviteBaseUrl(config);
    return baseUrl ? withCrossAppParams(`${baseUrl}${inviteMenuItem().externalPath}`, organizationId) : inviteMenuItem().path;
}

//A single role is available on the Invite domain as /roles (the application) + /roles/{id} (the route)
export const inviteRoleHref = (config, roleId, organizationId) => {
    const baseUrl = inviteBaseUrl(config);
    return baseUrl ? withCrossAppParams(`${baseUrl}/roles/roles/${roleId}`, organizationId) : inviteMenuItem().path;
}

//The form in Invite to invite users for one or more roles
export const inviteNewInvitationHref = (config, organizationId) => {
    const baseUrl = inviteBaseUrl(config);
    return baseUrl ? withCrossAppParams(`${baseUrl}/roles/invitation/new`, organizationId) : inviteMenuItem().path;
}

export const activeMenuItem = currentLocation => {
    const path = currentLocation.pathname;
    const items = [...allMenuGroups.map(group => group.items).flat(), supportMenuItem];

    // Prefer an exact match first, e.g. "/external/sram" vs "/external/serviceDesk" -
    // both share the "/external" prefix, so only a full-path match tells them apart.
    const exactMatch = items.find(item => item.path === path);
    if (exactMatch) {
        return exactMatch.name;
    }

    // Fall back to a prefix match on the first two path segments for routes with a
    // dynamic id, e.g. "/organization/:id" matching item.path "/organization/organizationId".
    const secondSlash = path.indexOf('/', 1);
    const strippedPath = secondSlash === -1 ? path : path.substring(0, secondSlash);
    const activeItem = items.find(item => item.path.startsWith(strippedPath));
    return activeItem?.name || mainMenuItems.home;
}

