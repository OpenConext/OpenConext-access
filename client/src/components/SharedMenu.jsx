import I18n from "../locale/I18n";
import "./SharedMenu.scss"
import {Link, useLocation} from "react-router";
import React, {useMemo} from "react";
import {useShallow} from "zustand/react/shallow";
import {
    DropdownMenu,
    DropdownMenuContent,
    DropdownMenuGroup,
    DropdownMenuItem,
    DropdownMenuTrigger,
    Sidebar,
    SidebarContent,
    SidebarFooter,
    SidebarGroup,
    SidebarGroupContent,
    SidebarGroupLabel,
    SidebarHeader,
    SidebarMenu,
    SidebarMenuButton,
    SidebarMenuItem,
    SidebarSeparator
} from "@surfnet/curve-react";
import {CaretUpDownIcon, CheckIcon} from "@phosphor-icons/react";

import {useAppStore} from "../stores/AppStore.js";
import {allMenuGroups, inviteRolesHref} from "../utils/MenuItems.js";
import Logo from "../icons/logo2.svg";
import {UserMenu} from "./UserMenu.jsx";
import {OverridableComponent} from "../contexts/CustomizationContext.tsx";

export const SharedMenu = ({setIsAuthenticated}) => {

    const {menuItems, currentOrganization, activeMenuItem, user, config} = useAppStore(useShallow(state => ({
        config: state.config,
        menuItems: state.menuItems,
        currentOrganization: state.currentOrganization,
        activeMenuItem: state.activeMenuItem,
        user: state.user
    })));

    const currentLocation = useLocation();

    const filteredMenuGroups = useMemo(() => {
        return allMenuGroups
            .map(menuGroup => ({
                label: menuGroup.label ? I18n.t(`navigation.${menuGroup.label}`) : null,
                className: menuGroup.className,
                items: menuGroup.items
                    .filter(menuItem => menuItems.includes(menuItem.name))
                    .map(menuItem => ({
                        Logo: menuItem.Logo,
                        label: I18n.t(`navigation.${menuItem.name}`),
                        name: menuItem.name,
                        active: menuItem.name === activeMenuItem,
                        href: menuItem.path.replace("organizationId", currentOrganization?.id),
                        externalHref: menuItem.externalConfigKey && config[menuItem.externalConfigKey] &&
                        config[menuItem.externalSameTabConfigKey] ?
                            inviteRolesHref(config, currentOrganization?.id) : null
                    }))
            }))
            .filter(menuGroup => menuGroup.items.length > 0);
    }, [activeMenuItem, menuItems, currentOrganization, config]);

    const setActiveMenuItemState = menuItem => {
        useAppStore.setState(() => ({
            activeMenuItem: menuItem.name
        }));
    }

    if (currentLocation.pathname === "/landing" || currentLocation.pathname.startsWith("/join")
        || currentLocation.pathname.startsWith("/relax")) {
        return null;
    }

    const organizations = (user.organizationMemberships || []).map(om => om.organization);
    const canSwitchOrganization = organizations.length > 1;

    const organizationButtonContent = (
        <>
            <span className="organization-name">{currentOrganization?.name}</span>
            {canSwitchOrganization && <CaretUpDownIcon className="organization-caret"/>}
        </>
    );

    return (
        <>
            <Sidebar collapsible="icon">
                <SidebarHeader>
                    <SidebarMenu className="brand-menu">
                        <SidebarMenuItem>
                            <SidebarMenuButton size="lg" className="brand-button" render={
                                <Link to="/" className="brand-logo">
                                    <OverridableComponent appCustomizationReactNodeKey="appLogo">
                                        <Logo />
                                    </OverridableComponent>
                                </Link>
                            }/>
                        </SidebarMenuItem>
                    </SidebarMenu>
                    <SidebarSeparator/>
                    <SidebarMenu className="organization-menu">
                        <SidebarMenuItem>
                            {canSwitchOrganization ?
                                <DropdownMenu>
                                    <DropdownMenuTrigger render={
                                        <SidebarMenuButton size="lg">
                                            {organizationButtonContent}
                                        </SidebarMenuButton>
                                    }/>
                                    <DropdownMenuContent align="start" className="organization-switch-content">
                                        <DropdownMenuGroup>
                                            {organizations.map(org =>
                                                <DropdownMenuItem key={org.id}
                                                                  render={
                                                                      <Link to="/home" reloadDocument
                                                                            onClick={() => localStorage.setItem("organization", org.id.toString())}>
                                                                          <span className="organization-option-name">{org.name}</span>
                                                                          {currentOrganization?.id === org.id && <CheckIcon/>}
                                                                      </Link>
                                                                  }/>
                                            )}
                                        </DropdownMenuGroup>
                                    </DropdownMenuContent>
                                </DropdownMenu>
                                :
                                <SidebarMenuButton size="lg" className="organization-name-static">
                                    {organizationButtonContent}
                                </SidebarMenuButton>}
                        </SidebarMenuItem>
                    </SidebarMenu>
                    <SidebarSeparator/>
                </SidebarHeader>
                <SidebarContent>
                    {filteredMenuGroups.map((group, index) =>
                        <SidebarGroup key={index} className={group.className}>
                            {group.label && <SidebarGroupLabel>{group.label}</SidebarGroupLabel>}
                            <SidebarGroupContent>
                                <SidebarMenu>
                                    {group.items.map(item =>
                                        <SidebarMenuItem key={item.name}>
                                            <SidebarMenuButton isActive={item.active}
                                                               render={item.externalHref ?
                                                                   <a href={item.externalHref}>
                                                                       <item.Logo/>
                                                                       <span>{item.label}</span>
                                                                   </a> :
                                                                   <Link to={item.href}
                                                                         onClick={() => setActiveMenuItemState(item)}>
                                                                       <item.Logo/>
                                                                       <span>{item.label}</span>
                                                                   </Link>
                                                               }/>
                                        </SidebarMenuItem>
                                    )}
                                </SidebarMenu>
                            </SidebarGroupContent>
                        </SidebarGroup>
                    )}
                </SidebarContent>
                <SidebarFooter>
                    <SidebarMenu>
                        <SidebarMenuItem>
                            <UserMenu setIsAuthenticated={setIsAuthenticated}/>
                        </SidebarMenuItem>
                    </SidebarMenu>
                </SidebarFooter>
            </Sidebar>
        </>
    );
}
