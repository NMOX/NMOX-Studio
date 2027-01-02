package org.nmox.studio.rack.engine;

/** Shows which program holds which port: the table SONAR has, for whoever meets a port in use. */
public interface PortOwners {

    /** EDT. Opens the table; {@code port} is selected once it is found, and may be 0 where nobody knows it. */
    void show(int port);
}
