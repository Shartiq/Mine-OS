package pixelpc.client.cinema;

// Opens the control panel of a running cinema and takes a screenshot of every page.
final class CinemaUiScript {
    private final CinemaWorldTest t;
    private final CinemaScripts room;
    CinemaUiScript(CinemaWorldTest t,CinemaScripts room) { this.t=t; this.room=room; }
    void run() { room.build(); }
}
