import "./UserHome.scss";
import React, {useEffect, useState} from "react";
import {useAppStore} from "../stores/AppStore";
import {Alert, AlertDescription, AlertTitle, Badge, Button, Card, CardContent, CardDescription, CardTitle, Spinner} from "@surfnet/curve-react";
import {ArrowRightIcon, HourglassHighIcon, HourglassIcon} from "@phosphor-icons/react";
import I18n from "../locale/I18n";
import {isEmpty, sanitize} from "../utils/Utils.js";
import {Link, Navigate, useNavigate} from "react-router";
import {mainMenuItems} from "../utils/MenuItems.js";
import {useShallow} from "zustand/react/shallow";
import WelcomeAddApps from "../icons/figma/welcome-add-apps.svg";
import WelcomeDiscoverApps from "../icons/figma/welcome-discover-apps.svg";
import WelcomeSetupAccess from "../icons/figma/welcome-setup-access.svg";
import PendingApprovalStamp from "../icons/figma/pending-approval-stamp.svg";
import PendingApprovalHand from "../icons/figma/pending-approval-hand.svg";
import {getParameterByName} from "../utils/QueryParameters.js";
import {scopeServiceProviders} from "../utils/Manage.js";
import {
    authorities,
    currentUserMembershipAuthority,
    hasApplicationWriteAccess,
    hasCreateApplicationAccess
} from "../utils/Permissions.js";
import {convertServerApplicationToClient} from "../utils/Application.js";
import OpenTasks from "./OpenTasks.jsx";
import {
    applicationsCountByOrganization,
    auditLogTasks,
    myRoles,
    organizationApplicationsById,
    publicServiceProviders
} from "../api/index.js";
import UserHomeMember from "./UserHomeMember.jsx";

const HomeWelcome = () => (
    <div className="home-welcome">
        <h1>{I18n.t("userHome.title")}</h1>
        <p>{I18n.t("userHome.subTitle")}</p>
    </div>
);

//An external user who only requested to join an organization has nothing to activate yet
const WaitingForMembershipHome = ({joinRequest}) => (
    <div className="home-container waiting-for-membership">
        <HomeWelcome/>
        <div className="waiting-card">
            <Alert variant={"info"} className="w-full">
                <HourglassHighIcon/>
                <AlertTitle dangerouslySetInnerHTML={{__html: sanitize(I18n.t("userHome.newJoinRequestDescription", {name: joinRequest.organization.name}))}}/>
            </Alert>
            <div className="waiting-illustration" aria-hidden="true">
                <PendingApprovalStamp className="stamp"/>
                <PendingApprovalHand className="hand"/>
            </div>
        </div>
    </div>
);

//The home of a user within an organization. What is shown depends on the organization and the authority of the user:
// - admin of an institution: the tiles and the open tasks
// - member / guest of an institution: the tiles and the apps and roles the user manages
// - everyone in an external organization: the apps and roles the user manages
//Without any apps, roles and tasks this is the zero state: large tiles with an illustration to get started
const OrganizationHome = () => {

    //The roles are fetched by UserHome and null until they are
    const {user, currentOrganization, config, roles} = useAppStore(useShallow(state => ({
        user: state.user,
        currentOrganization: state.currentOrganization,
        config: state.config,
        roles: state.roles
    })));

    const navigate = useNavigate();
    //All the counts, apps and tasks are null until they are fetched
    const [appsCount, setAppsCount] = useState(null);
    const [discoverAppsCount, setDiscoverAppsCount] = useState(null);
    const [connectedAppsCount, setConnectedAppsCount] = useState(null);
    const [managedApps, setManagedApps] = useState(null);
    const [tasks, setTasks] = useState(null);

    const isInstitution = !isEmpty(currentOrganization.manageIdentifier);
    const membership = (user.organizationMemberships || []).find(m => m.organization.id === currentOrganization.id);
    //The open tasks are only for institution admins, they are the only ones who can handle them
    const isInstitutionAdmin = isInstitution && currentUserMembershipAuthority(user, membership) === authorities.ADMIN;
    const maySeeAccessibleApps = isInstitutionAdmin || hasCreateApplicationAccess(user, currentOrganization);

    useEffect(() => {
        useAppStore.setState({
            breadcrumbPaths: [
                {path: "/home", value: I18n.t("breadCrumb.home"), menuItemName: mainMenuItems.home}
            ]
        });
    }, []);

    useEffect(() => {
        //When the count is not available (undefined) the tile is rendered without it
        applicationsCountByOrganization(currentOrganization.id).then(setAppsCount).catch(() => setAppsCount(undefined));
        if (isInstitution) {
            //The counts must equal the number of apps in the overviews, so apply the same scoping to the same data
            publicServiceProviders(currentOrganization.manageIdentifier).then(res => {
                setDiscoverAppsCount(scopeServiceProviders(res, currentOrganization, false).length);
                setConnectedAppsCount(scopeServiceProviders(res, currentOrganization, true).length);
            });
        }
        if (isInstitutionAdmin) {
            auditLogTasks(currentOrganization.id).then(setTasks).catch(() => setTasks([]));
        } else {
            //Only the applications the user is allowed to edit are managed by the user
            organizationApplicationsById(currentOrganization.id)
                .then(res => setManagedApps(res.applications
                    .map(application => convertServerApplicationToClient(application))
                    .filter(application => hasApplicationWriteAccess(user, application))
                    .sort((a1, a2) => a1.name.toLowerCase().localeCompare(a2.name.toLowerCase()))))
                .catch(() => setManagedApps([]));
        }
    }, [currentOrganization, user, isInstitution, isInstitutionAdmin]);

    //An admin manages all the apps of the institution. The tasks can take a while, so don't wait for them if there are apps
    const adminHasContent = isInstitutionAdmin && ((appsCount !== null && appsCount !== 0) || !isEmpty(roles) || !isEmpty(tasks));
    const isLoading = isInstitutionAdmin ?
        !adminHasContent && (appsCount === null || roles === null || tasks === null) :
        managedApps === null || roles === null;

    if (isLoading) {
        return <div className="loading-container"><Spinner className="size-8"/></div>
    }

    const zeroState = isInstitutionAdmin ? !adminHasContent : isEmpty(managedApps) && isEmpty(roles);

    const setActiveMenuItemState = menuItem => {
        useAppStore.setState(() => ({
            activeMenuItem: menuItem
        }));
    }

    const alertInfo = () => {
        const isNew = getParameterByName("new") && !config.testEnvironment;
        if (isNew) {
            return (
                <Alert variant={"info"} className="w-[520px]">
                    <HourglassIcon/>
                    <AlertTitle dangerouslySetInnerHTML={{__html: sanitize(I18n.t("userHome.newOrganizationTitle", {name: currentOrganization.name}))}}/>
                    <AlertDescription dangerouslySetInnerHTML={{__html: sanitize(I18n.t("userHome.newOrganizationDescription"))}}/>
                </Alert>
            )
        }
        return null;
    }

    //The titleKey is for the tiles with a different text for members, who can't activate apps or change the access
    const welcomeCard = ({key, titleKey = key, Illustration, menuItem, path, color, count}) => (
        <Card key={key} className="welcome-card" onClick={e => {
            //The link inside the card handles its own click
            if (!e.target.closest("a")) {
                setActiveMenuItemState(menuItem);
                navigate(path);
            }
        }}>
            <CardContent>
                <CardTitle>{I18n.t(`userHome.${titleKey}.title`)}</CardTitle>
                {zeroState && <>
                    <div className="illustration" aria-hidden="true">
                        <Illustration/>
                    </div>
                    <CardDescription>{I18n.t(`userHome.${titleKey}.description`)}</CardDescription>
                </>}
                <div className="action-row">
                    <Button variant="link" className={`link-${color}`} nativeButton={false} render={
                        <Link to={path} onClick={() => setActiveMenuItemState(menuItem)}>
                            <span dangerouslySetInnerHTML={{__html: sanitize(I18n.t(`userHome.${key}.action`))}}/>
                            <ArrowRightIcon/>
                        </Link>
                    }/>
                    {count !== undefined &&
                        <Badge className={`apps-count-badge badge-${color}`}>
                            {count === null ? <Spinner/> : I18n.t("userHome.appsCount", {count})}
                        </Badge>}
                </div>
            </CardContent>
        </Card>
    );

    const stateClassName = zeroState ? "zero-state" : isInstitutionAdmin ? "admin-home" : "member-home";

    return (
        <div className={`home-container ${stateClassName}`}>
            <HomeWelcome/>
            {alertInfo()}
            {(isInstitution || zeroState) &&
                <div className="info-container">
                    {welcomeCard({
                        key: "addApps",
                        Illustration: WelcomeAddApps,
                        menuItem: mainMenuItems.yourApps,
                        path: `/organization/${currentOrganization.id}`,
                        color: "green",
                        count: appsCount,
                    })}
                    {/*The catalogue is for activating apps, which is something for institutions only*/}
                    {isInstitution && welcomeCard({
                        key: "discoverApps",
                        titleKey: isInstitutionAdmin ? "discoverApps" : "discoverAppsMember",
                        Illustration: WelcomeDiscoverApps,
                        menuItem: mainMenuItems.catalogue,
                        path: "/catalogue",
                        color: "blue",
                        count: discoverAppsCount,
                    })}
                    {(isInstitution && maySeeAccessibleApps) && welcomeCard({
                        key: "setupAccess",
                        titleKey: isInstitutionAdmin ? "setupAccess" : "setupAccessMember",
                        Illustration: WelcomeSetupAccess,
                        menuItem: mainMenuItems.accessibleApps,
                        path: "/accessible-apps",
                        color: "purple",
                        count: connectedAppsCount,
                    })}
                </div>}
            {(!zeroState && !isInstitutionAdmin) && <UserHomeMember apps={managedApps} roles={roles}/>}
            {!isEmpty(tasks) && <OpenTasks tasks={tasks} organizationId={currentOrganization.id}/>}
        </div>
    )
};

const UserHome = () => {

    const {user, currentOrganization} = useAppStore(useShallow(state => ({
        user: state.user,
        currentOrganization: state.currentOrganization
    })));

    //The roles in Invite are fetched for every user. Invite can be unavailable, the home page must not depend on it
    useEffect(() => {
        myRoles()
            .then(res => useAppStore.setState({roles: res || []}))
            .catch(() => useAppStore.setState({roles: []}));
    }, [user]);

    const isWaitingForMembership = isEmpty(currentOrganization?.id) && !isEmpty(user.joinRequests);

    useEffect(() => {
        if (isWaitingForMembership) {
            useAppStore.setState({
                breadcrumbPaths: [
                    {path: "/home", value: I18n.t("breadCrumb.home"), menuItemName: mainMenuItems.home}
                ]
            });
        }
    }, [isWaitingForMembership]);

    if (isWaitingForMembership) {
        return <WaitingForMembershipHome joinRequest={user.joinRequests[0]}/>;
    }
    if (isEmpty(currentOrganization?.id)) {
        return <Navigate to="/landing" replace/>;
    }
    //The key ensures nothing of the previous organization is shown after switching
    return <OrganizationHome key={currentOrganization.id}/>;
};
export default UserHome;
