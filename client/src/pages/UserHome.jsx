import "./UserHome.scss";
import React, {useEffect, useState} from "react";
import {useAppStore} from "../stores/AppStore";
import {Alert, AlertDescription, AlertTitle, Badge, Button, Card, CardContent, CardDescription, CardTitle, Spinner} from "@surfnet/curve-react";
import {ArrowRightIcon, HourglassIcon} from "@phosphor-icons/react";
import I18n from "../locale/I18n";
import {isEmpty, sanitize} from "../utils/Utils.js";
import {Link, Navigate, useNavigate} from "react-router";
import {mainMenuItems} from "../utils/MenuItems.js";
import {useShallow} from "zustand/react/shallow";
import WelcomeAddApps from "../icons/figma/welcome-add-apps.svg";
import WelcomeDiscoverApps from "../icons/figma/welcome-discover-apps.svg";
import WelcomeSetupAccess from "../icons/figma/welcome-setup-access.svg";
import WelcomeWaiting from "../icons/figma/welcome-waiting.svg";
import {getParameterByName} from "../utils/QueryParameters.js";
import {scopeServiceProviders} from "../utils/Manage.js";
import {authorities, currentUserMembershipAuthority, hasCreateApplicationAccess} from "../utils/Permissions.js";
import OpenTasks from "./OpenTasks.jsx";
import {applicationsCountByOrganization, myRoles, publicServiceProviders} from "../api/index.js";
import UserHomeMember from "./UserHomeMember.jsx";

//zeroState: the home of a user without apps (or roles) to manage, see UserHomeMember
const UserHome = ({zeroState = false}) => {

    const {user, currentOrganization, config} = useAppStore(useShallow(state => ({
        config: state.config,
        user: state.user,
        currentOrganization: state.currentOrganization
    })));

    const navigate = useNavigate();
    const [appsCount, setAppsCount] = useState(null);
    const [discoverAppsCount, setDiscoverAppsCount] = useState(null);
    const [connectedAppsCount, setConnectedAppsCount] = useState(null);

    let newLocation = null;
    if (isEmpty(user.joinRequests) && isEmpty(currentOrganization?.id)) {
        newLocation = "/landing"
    }

    //An external user who only requested to join an organization has nothing to activate yet
    const isWaitingForMembership = isEmpty(currentOrganization?.id) && !isEmpty(user.joinRequests);

    const isVendor = isEmpty(currentOrganization?.manageIdentifier);
    const maySeeAccessibleApps = hasCreateApplicationAccess(user, currentOrganization);
    //Only the admins of an institution get the tiles and the open tasks (and users without an organization), all others
    //(members, guests and everyone in an external organisation) get the apps and roles they manage
    const membership = (user.organizationMemberships || []).find(m => m.organization.id === currentOrganization?.id);
    const isInstitutionAdmin = !isVendor && currentUserMembershipAuthority(user, membership) === authorities.ADMIN;
    const delegateToMember = !zeroState && !isEmpty(currentOrganization?.id) && !isInstitutionAdmin;
    //The open tasks are only for institution admins, they are the only ones who can handle them
    const isOrgAdmin = !zeroState && !isEmpty(currentOrganization?.id) && (user.superUser || (user.organizationMemberships || [])
        .some(m => m.authority === authorities.ADMIN && m.organization.id === currentOrganization.id));

    //The roles in Invite are fetched for every user, the zero state is rendered by UserHomeMember which has them already.
    //Invite can be unavailable, the home page must not depend on it
    useEffect(() => {
        if (!zeroState) {
            myRoles()
                .then(res => useAppStore.setState({roles: res || []}))
                .catch(() => useAppStore.setState({roles: []}));
        }
    }, [zeroState, user]);

    useEffect(() => {
        if (newLocation === null && !delegateToMember) {
            useAppStore.setState({
                breadcrumbPaths: [
                    {path: "/home", value: I18n.t("breadCrumb.home"), menuItemName: mainMenuItems.home}
                ]
            });
        }
    }, [newLocation, delegateToMember]);

    //Fetched asynchronously - the page renders immediately and each badge shows a
    //Spinner in the meantime, so this must not block the initial render.
    useEffect(() => {
        if (newLocation === null && !delegateToMember) {
            if (currentOrganization?.id && !zeroState) {
                applicationsCountByOrganization(currentOrganization.id).then(setAppsCount);
            }
            //The counts must equal the number of apps in the overviews, so apply the same scoping to the same data.
            //The catalogue is visible for everyone, vendors (without an identity provider) included
            publicServiceProviders(currentOrganization?.manageIdentifier).then(res => {
                setDiscoverAppsCount(scopeServiceProviders(res, currentOrganization, false).length);
                setConnectedAppsCount(scopeServiceProviders(res, currentOrganization, true).length);
            });
        }
    }, [newLocation]);// eslint-disable-line react-hooks/exhaustive-deps

    if (newLocation !== null) {
        return <Navigate to={newLocation} replace/>;
    }
    if (delegateToMember) {
        return <UserHomeMember/>;
    }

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
                    <AlertTitle dangerouslySetInnerHTML={{__html: sanitize(I18n.t("userHome.newOrganizationTitle", {name: currentOrganization?.name}))}}/>
                    <AlertDescription dangerouslySetInnerHTML={{__html: sanitize(I18n.t("userHome.newOrganizationDescription"))}}/>
                </Alert>
            )
        }
        if (!currentOrganization?.id && !isEmpty(user.joinRequests)) {
            return (
                <Alert variant={"info"} className="w-[520px]">
                    <HourglassIcon/>
                    <AlertTitle dangerouslySetInnerHTML={{__html: sanitize(I18n.t("userHome.newJoinRequestDescription", {name: user.joinRequests[0].organization.name}))}}/>
                </Alert>
            )
        }
    }

    const welcomeCard = (key, Illustration, menuItem, path, linkColorClass, badgeColorClass, count) => (
        <Card key={key} className="welcome-card" onClick={e => {
            //The link inside the card handles its own click
            if (!e.target.closest("a")) {
                setActiveMenuItemState(menuItem);
                navigate(path);
            }
        }}>
            <CardContent>
                <CardTitle>{I18n.t(`userHome.${key}.title`)}</CardTitle>
                {Illustration &&
                    <div className="illustration">
                        <Illustration/>
                    </div>}
                <CardDescription>{I18n.t(`userHome.${key}.description`)}</CardDescription>
                <div className="action-row">
                    <Button variant="link" className={linkColorClass} nativeButton={false} render={
                        <Link to={path} onClick={() => setActiveMenuItemState(menuItem)}>
                            <span dangerouslySetInnerHTML={{__html: sanitize(I18n.t(`userHome.${key}.action`))}}/>
                            <ArrowRightIcon/>
                        </Link>
                    }/>
                    {count !== undefined &&
                        <Badge className={`apps-count-badge ${badgeColorClass}`}>
                            {count === null ? <Spinner/> : I18n.t("userHome.appsCount", {count})}
                        </Badge>}
                </div>
            </CardContent>
        </Card>
    );
    return (
        <div className="home-container">
            <div className="home-welcome">
                <h1 className="text-[length:var(--text-2xl-font-size)] m-0">{I18n.t("userHome.title")}</h1>
                <p>{I18n.t("userHome.subTitle")}</p>
            </div>
            {alertInfo()}
            {isWaitingForMembership ?
                <div className="waiting-illustration" aria-hidden="true">
                    <WelcomeWaiting/>
                </div> :
            <div className={`info-container${zeroState ? " zero-state" : ""}`}>
                {/*Nothing to count in the zero state*/}
                {currentOrganization?.id && welcomeCard("addApps", WelcomeAddApps, mainMenuItems.yourApps, `/organization/${currentOrganization.id}`, "link-green", "badge-green", zeroState ? undefined : appsCount)}
                {/*The catalogue is for activating apps, which is something for institutions only*/}
                {!(zeroState && isVendor) && welcomeCard("discoverApps", WelcomeDiscoverApps, mainMenuItems.catalogue, "/catalogue", "link-blue", "badge-blue", discoverAppsCount)}
                {(!zeroState && !isVendor && maySeeAccessibleApps) && welcomeCard("setupAccess", WelcomeSetupAccess, mainMenuItems.accessibleApps, "/accessible-apps", "link-purple", "badge-purple", connectedAppsCount)}
            </div>}
            {(isOrgAdmin && !isVendor) && <OpenTasks organizationId={currentOrganization.id}/>}
        </div>
    )
};
export default UserHome;
