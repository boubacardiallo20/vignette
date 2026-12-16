package fr.reveil.radio;

/** Les flux en direct de Radio France. Le second sert si le premier ne répond pas. */
enum Station {
    INTER("France Inter", "franceinter"),
    INFO("franceinfo", "franceinfo"),
    CULTURE("France Culture", "franceculture"),
    MUSIQUE("France Musique", "francemusique"),
    FIP("Fip", "fip");

    final String title;
    final String[] urls;

    Station(String title, String path) {
        this.title = title;
        this.urls = new String[]{
                "https://icecast.radiofrance.fr/" + path + "-midfi.mp3",
                "https://icecast.radiofrance.fr/" + path + "-hifi.aac"
        };
    }
}
