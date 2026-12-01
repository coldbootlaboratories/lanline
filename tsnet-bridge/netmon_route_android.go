//go:build android

package lanlinetsnet

import "tailscale.com/net/netmon"

func updateAndroidDefaultRoute(ifName string, gatewayIP string) {
	netmon.UpdateLastKnownDefaultRouteInterface(ifName)
	netmon.UpdateLastKnownDefaultGateway(gatewayIP)
}
