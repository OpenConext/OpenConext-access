import "./UserHomeMember.scss";
import React from "react";
import {Link} from "react-router";
import {useShallow} from "zustand/react/shallow";
import {Badge, Button} from "@surfnet/curve-react";
import {ArrowRightIcon, CaretRightIcon} from "@phosphor-icons/react";
import I18n from "../locale/I18n";
import {useAppStore} from "../stores/AppStore";
import {isEmpty} from "../utils/Utils.js";
import {hasCreateApplicationAccess} from "../utils/Permissions.js";
import {applicationPath, roleApplicationNames} from "../utils/Application.js";
import {inviteNewInvitationHref, inviteRoleHref, mainMenuItems} from "../utils/MenuItems.js";
import {ApplicationStatusBadge} from "../components/ApplicationStatusBadge.jsx";
import {AppLogo} from "../components/AppLogo.jsx";

const MAX_ROLE_APPLICATIONS = 2;

const SectionHeader = ({title, buttonLabel, buttonLink, buttonSize, onClick}) => (
    <div className="section-header">
        <h2>{title}</h2>
        {buttonLabel &&
            <Button size={buttonSize} nativeButton={false} render={
                <Link to={buttonLink} onClick={onClick}>
                    {buttonLabel}
                    <ArrowRightIcon/>
                </Link>
            }/>}
    </div>
);

//The apps and roles the user manages, see UserHome
const UserHomeMember = ({apps, roles}) => {

    const {user, currentOrganization, config} = useAppStore(useShallow(state => ({
        user: state.user,
        currentOrganization: state.currentOrganization,
        config: state.config
    })));

    const mayAddApp = hasCreateApplicationAccess(user, currentOrganization);
    //The buttons are smaller below the tiles, which are only there for an institution
    const buttonSize = isEmpty(currentOrganization.manageIdentifier) ? "default" : "sm";
    const setActiveMenuItem = menuItem => useAppStore.setState({activeMenuItem: menuItem});

    const roleRow = role => {
        const names = roleApplicationNames(role, I18n.locale);
        const rest = names.length - MAX_ROLE_APPLICATIONS;
        const content = (
            <>
                <div className="item-content">
                    <span className="item-title">{role.name}</span>
                    <span className="item-description">{I18n.t("userHome.usersCount", {count: role.userRoleCount || 0})}</span>
                </div>
                <div className="role-applications">
                    {names.slice(0, MAX_ROLE_APPLICATIONS).map(name => <Badge key={name} variant="outline">{name}</Badge>)}
                    {rest > 0 && <span>{`+${rest}`}</span>}
                </div>
                <CaretRightIcon size={24}/>
            </>
        );
        const roleHref = inviteRoleHref(config, role.id, currentOrganization.id);
        return roleHref.startsWith("http") ?
            <a key={role.id} className="item role-item" href={roleHref}>{content}</a> :
            <Link key={role.id} className="item role-item" to={roleHref}
                  onClick={() => setActiveMenuItem(mainMenuItems.invite)}>{content}</Link>;
    }

    return (
        <div className="user-home-member">
            {(!isEmpty(apps) || mayAddApp) &&
            <section>
                <SectionHeader title={I18n.t("userHome.appsYouManage")}
                               buttonLabel={mayAddApp ? I18n.t("userHome.addApp") : null}
                               buttonLink="/application/new"
                               buttonSize={buttonSize}
                               onClick={() => setActiveMenuItem(mainMenuItems.yourApps)}/>
                {!isEmpty(apps) &&
                <div className="items">
                    {apps.map(application =>
                        <Link key={application.id} className="item app-item" to={applicationPath(application)}>
                            <AppLogo className="app-logo" src={application.logoUrl}/>
                            <span className="item-title">{application.name}</span>
                            <ApplicationStatusBadge application={application}/>
                            <CaretRightIcon size={24}/>
                        </Link>)}
                </div>}
            </section>}
            {!isEmpty(roles) &&
            <section>
                <SectionHeader title={I18n.t("userHome.rolesYouManage")}
                               buttonLabel={I18n.t("userHome.newInvitation")}
                               buttonLink={inviteNewInvitationHref(config, currentOrganization.id)}
                               buttonSize={buttonSize}
                               onClick={() => setActiveMenuItem(mainMenuItems.invite)}/>
                <div className="items">
                    {roles.map(roleRow)}
                </div>
            </section>}
        </div>
    );
};
export default UserHomeMember;
