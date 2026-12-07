package net.minecraftforge.fml.relauncher;

// Do not remain this when build
public enum Side {
    CLIENT,
    SERVER;

    public boolean isServer()
    {
        return !isClient();
    }

    public boolean isClient()
    {
        return this == CLIENT;
    }
}
