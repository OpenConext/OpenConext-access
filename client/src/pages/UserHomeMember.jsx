import "./UserHomeMember.scss";
import React from "react";
import {Link} from "react-router";
import {useShallow} from "zustand/react/shallow";
import {Badge, Button, Item, ItemActions, ItemContent, ItemDescription, ItemMedia, ItemTitle} from "@surfnet/curve-react";
import {ArrowRightIcon, CaretRightIcon} from "@phosphor-icons/react";
import I18n from "../locale/I18n";
import {useAppStore} from "../stores/AppStore";
import {isEmpty} from "../utils/Utils.js";
import {hasCreateApplicationAccess} from "../utils/Permissions.js";
import {applicationPath, roleApplicationNames} from "../utils/Application.js";
import {inviteNewInvitationHref, inviteRoleHref, mainMenuItems} from "../utils/MenuItems.js";
import {ApplicationStatusBadge} from "../components/ApplicationStatusBadge.jsx";
import {AppLogo} from "../components/AppLogo.jsx";
import {ItemCard} from "../components/ItemCard.jsx";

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

//The apps and roles the user manages, see UserHome. A section without any apps or roles is not visible at all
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
                <ItemContent>
                    <ItemTitle>{role.name}</ItemTitle>
                    <ItemDescription>{I18n.t("userHome.usersCount", {count: role.userRoleCount || 0})}</ItemDescription>
                </ItemContent>
                <ItemActions className="role-applications">
                    {names.slice(0, MAX_ROLE_APPLICATIONS).map(name => <Badge key={name} variant="outline">{name}</Badge>)}
                    {rest > 0 && <span>{`+${rest}`}</span>}
                </ItemActions>
                <CaretRightIcon size={24}/>
            </>
        );
        const roleHref = inviteRoleHref(config, role.id, currentOrganization.id);
        const link = roleHref.startsWith("http") ?
            <a href={roleHref}>{content}</a> :
            <Link to={roleHref} onClick={() => setActiveMenuItem(mainMenuItems.invite)}>{content}</Link>;
        return <Item key={role.id} className="clickable" render={link}/>;
    }

    return (
        <div className="user-home-member">
            {!isEmpty(apps) &&
            <section>
                <SectionHeader title={I18n.t("userHome.appsYouManage")}
                               buttonLabel={mayAddApp ? I18n.t("userHome.addApp") : null}
                               buttonLink="/application/new"
                               buttonSize={buttonSize}
                               onClick={() => setActiveMenuItem(mainMenuItems.yourApps)}/>
                <ItemCard>
                    {apps.map(application =>
                        <Item key={application.id} className="clickable app-item" render={
                            <Link to={applicationPath(application)}>
                                <ItemMedia>
                                    <AppLogo className="app-logo" src={application.logoUrl}/>
                                </ItemMedia>
                                <ItemContent>
                                    <ItemTitle>{application.name}</ItemTitle>
                                </ItemContent>
                                <ApplicationStatusBadge application={application}/>
                                <CaretRightIcon size={24}/>
                            </Link>
                        }/>)}
                </ItemCard>
            </section>}
            {!isEmpty(roles) &&
            <section>
                <SectionHeader title={I18n.t("userHome.rolesYouManage")}
                               buttonLabel={I18n.t("userHome.newInvitation")}
                               buttonLink={inviteNewInvitationHref(config, currentOrganization.id)}
                               buttonSize={buttonSize}
                               onClick={() => setActiveMenuItem(mainMenuItems.invite)}/>
                <ItemCard>
                    {roles.map(roleRow)}
                </ItemCard>
            </section>}
        </div>
    );
};
export default UserHomeMember;
