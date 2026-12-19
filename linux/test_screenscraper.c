/* screenscraper.c's reading of answers and names, over answers of the API's shape with invented games. No network. */
#include "screenscraper.h"

#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "pc_json.h"

static struct pc_json *json_of(const char *text, int http, int want) {
  char *body = strdup(text);
  struct pc_json *json;
  const int code = ss_answer(http, body, &json);
  if (code != want)
    fprintf(stderr, "read as %d, not %d: %.60s\n", code, want, text);
  assert(code == want);
  assert((json != NULL) == (want == 200));
  free(body);
  return json;
}

#define GAME(id, name, extra) "{\"id\":\"" id "\",\"noms\":[{\"region\":\"ss\",\"text\":\"" name "\"}]" extra "}"

int main(void) {
  // Refusals: mostly HTTP 200 and a line of French.
  json_of("Erreur : Rom/Iso/Dossier non trouv\xC3\xA9""e !", 404, 404);
  json_of("Erreur : Rom/Iso/Dossier non trouv\xC3\xA9""e !", 200, 404);
  json_of("Votre quota de scrape est d\xC3\xA9pass\xC3\xA9", 200, 430);
  json_of("API ferm\xC3\xA9""e pour les non membres", 200, 423);
  json_of("Erreur de login : V\xC3\xA9rifier vos identifiants !", 403, 401);
  json_of("<html>Bad gateway</html>", 502, 502);
  json_of("nothing like JSON", 200, 500);
  json_of("{\"header\":{\"success\":\"false\",\"error\":\"Erreur de login\"}}", 200, 401);
  assert(ss_fatal(401) && ss_fatal(430) && !ss_fatal(404) && !ss_fatal(502));

  // A game, with the trailing commas the API sometimes leaves, one of them inside a text.
  struct pc_json *j = json_of(
      "{\"header\":{\"success\":\"true\"},\"response\":{\"jeu\":{\"id\":\"1234\","
      "\"noms\":[{\"region\":\"eu\",\"text\":\"Emberpup EU\"},{\"region\":\"us\",\"text\":\"Emberpup\"},],"
      "\"synopsis\":[{\"langue\":\"fr\",\"text\":\"Bonjour\"},{\"langue\":\"en\",\"text\":\"A pup,] and\\n  its day.\"}],"
      "\"dates\":[{\"region\":\"us\",\"text\":\"2005-05-01\"}],\"developpeur\":{\"id\":\"1\",\"text\":\"Pup Works\"},"
      "\"editeur\":{\"text\":\"Pup House\"},\"joueurs\":{\"text\":\"1-4\"},\"note\":{\"text\":\"18\"},"
      "\"genres\":[{\"noms\":[{\"langue\":\"fr\",\"text\":\"Jeu de r\xC3\xB4le\"},{\"langue\":\"en\",\"text\":\"Role playing\"}]},"
      "{\"noms\":[{\"langue\":\"en\",\"text\":\"Adventure\"}]}],"
      "\"medias\":[{\"type\":\"ss\",\"url\":\"https://x.screenscraper.fr/ss\",\"region\":\"us\"},"
      "{\"type\":\"box-2D\",\"url\":\"https://x.screenscraper.fr/eu?a=1\",\"region\":\"eu\"},"
      "{\"type\":\"box-2D\",\"url\":\"https://x.screenscraper.fr/us?a=1\",\"region\":\"us\"},]}}}", 200, 200);
  struct ss_info g, back;
  assert(ss_game(j, 'E', "en", &g));
  assert(!strcmp(g.name, "Emberpup") && !strcmp(g.synopsis, "A pup,] and its day.") && !strcmp(g.genre, "Role playing / Adventure"));
  assert(!strcmp(g.developer, "Pup Works") && !strcmp(g.publisher, "Pup House") && !strcmp(g.players, "1-4"));
  assert(!strncmp(g.box, "https://x.screenscraper.fr/us?a=1&outputformat=png", 50));
  assert(ss_game(j, 'P', "fr", &g) && !strcmp(g.name, "Emberpup EU") && !strcmp(g.synopsis, "Bonjour") && strstr(g.box, "/eu?"));
  g.checked = 77;
  assert(ss_info_write("ss_test.txt", &g) && ss_info_read("ss_test.txt", &back));
  assert(back.found && back.checked == 77 && !strcmp(back.name, g.name) && !strcmp(back.synopsis, g.synopsis) && !back.box[0]);
  remove("ss_test.txt");
  pc_json_free(j);

  // A search: the game of that very name before one whose name only holds it; never the base game for a hack.
  j = json_of("{\"response\":{\"jeux\":[" GAME("1", "Pokemon Ultra Emberpup", "") "," GAME("2", "Pokemon Emberpup Version", "") "]}}", 200, 200);
  assert(ss_search(j, "Pok\xC3\xA9mon Emberpup (USA)", 'E', "en", &g) && !strcmp(g.name, "Pokemon Emberpup Version"));
  assert(ss_search(j, "Pok\xC3\xA9mon Ultra Emberpup", 'E', "en", &g) && !strcmp(g.name, "Pokemon Ultra Emberpup"));
  assert(!ss_search(j, "Pok\xC3\xA9mon Radical Emberpup", 'E', "en", &g));
  assert(!ss_search(j, "Pok\xC3\xA9mon E", 'E', "en", &g)); // one letter: a word of its own, or no match
  assert(!ss_search(j, "Pok\xC3\xA9mon Version", 'E', "en", &g));
  pc_json_free(j);
  j = json_of("{\"response\":{\"jeux\":[" GAME("3", "Pokemon R.O.W.E.", "") "," GAME("4", "Fire Pup", "") "]}}", 200, 200);
  assert(ss_search(j, "Pokemon ROWE", 'E', "en", &g) && ss_search(j, "FirePup", 'E', "en", &g));
  pc_json_free(j);
  j = json_of("{\"response\":{\"jeux\":[{}]}}", 200, 200); // an empty search
  assert(!ss_search(j, "Emberpup", 'E', "en", &g));
  pc_json_free(j);

  char q[64], url[1024], name[32];
  ss_query("Pok\xC3\xA9mon  \xC3\x89mber [!] (v1.2)", q, sizeof q);
  assert(!strcmp(q, "Pokemon Ember"));
  assert(!strcmp(ss_base_title("BPRE"), "Pokemon FireRed Version") && !ss_base_title("ABCD") && !ss_base_title(NULL));
  const char *const params[] = {"systemeid", "12", "md5", "", "romnom", "A & B (USA).gba", NULL};
  assert(ss_url(url, sizeof url, "jeuInfos.php", "me@x", "p&w=1", params));
  assert(strstr(url, "&ssid=me%40x&sspassword=p%26w%3D1&systemeid=12&romnom=A%20%26%20B%20%28USA%29.gba") && !strstr(url, "md5"));
  assert(!ss_url(url, 64, "jeuInfos.php", "me", "pw", params));
  j = json_of("{\"response\":{\"ssuser\":{\"id\":\"pup\",\"requeststoday\":\"12\",\"maxrequestsperday\":\"20000\"}}}", 200, 200);
  int used, most;
  assert(ss_account(j, name, sizeof name, &used, &most) && !strcmp(name, "pup") && used == 12 && most == 20000);
  pc_json_free(j);
  puts("screenscraper: ok");
  return 0;
}
