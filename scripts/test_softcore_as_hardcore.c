/* [WDS-BP] Unit test for the softcore-as-hardcore rc_client API surface.
 * Compiles against the REAL vendored rcheevos (app/src/main/cpp/rcheevos).
 * Verifies: set/get round-trip, the REAL hardcore flag is untouched,
 * NULL-client safety, and the log callback sees the toggle message. */
#include <stdio.h>
#include <string.h>
#include <rc_client.h>

static uint32_t test_read_memory(uint32_t address, uint8_t* buffer, uint32_t num_bytes, rc_client_t* client) {
  (void)address; (void)buffer; (void)num_bytes; (void)client;
  return 0;
}

static void test_server_call(const rc_api_request_t* request, rc_client_server_callback_t callback, void* callback_data, rc_client_t* client) {
  (void)request; (void)callback; (void)callback_data; (void)client;
}

static char last_log[256] = "";
static void test_log(const char* message, const rc_client_t* client) {
  (void)client;
  snprintf(last_log, sizeof(last_log), "%s", message);
}

static int g_pass = 0, g_fail = 0;
#define CHECK(desc, cond) do { \
  if (cond) { g_pass++; printf("PASS: %s\n", desc); } \
  else { g_fail++; printf("FAIL: %s\n", desc); } \
} while (0)

int main(void) {
  rc_client_t* client = rc_client_create(&test_read_memory, &test_server_call);
  CHECK("client created", client != NULL);

  rc_client_enable_logging(client, RC_CLIENT_LOG_LEVEL_INFO, &test_log);

  /* mirror the app bootstrap: the client's real hardcore state is set explicitly
   * (rcheevos ships hardcore ON by default - see rc_client.c rc_client_create) */
  rc_client_set_hardcore_enabled(client, 0);

  /* default: off, real hardcore off */
  CHECK("default softcore_as_hardcore is 0", rc_client_ra_get_softcore_as_hardcore(client) == 0);
  CHECK("default real hardcore is 0", rc_client_get_hardcore_enabled(client) == 0);

  /* enable: SAS on, REAL hardcore must stay off */
  rc_client_ra_set_softcore_as_hardcore(client, 1);
  CHECK("set(1) -> get() == 1", rc_client_ra_get_softcore_as_hardcore(client) == 1);
  CHECK("REAL hardcore stays 0 with SAS on", rc_client_get_hardcore_enabled(client) == 0);
  CHECK("log announced 'enabled'", strstr(last_log, "Softcore act as hardcore enabled") != NULL);

  /* real hardcore on + SAS on: get_hardcore_enabled reports the REAL state */
  rc_client_set_hardcore_enabled(client, 1);
  CHECK("real hardcore reports 1 when set", rc_client_get_hardcore_enabled(client) == 1);
  rc_client_ra_set_softcore_as_hardcore(client, 1); /* same value - no log change expected */
  CHECK("SAS stays 1", rc_client_ra_get_softcore_as_hardcore(client) == 1);

  /* back to plain softcore: both off */
  rc_client_set_hardcore_enabled(client, 0);
  rc_client_ra_set_softcore_as_hardcore(client, 0);
  CHECK("set(0) -> get() == 0", rc_client_ra_get_softcore_as_hardcore(client) == 0);
  CHECK("real hardcore back to 0", rc_client_get_hardcore_enabled(client) == 0);
  CHECK("log announced 'disabled'", strstr(last_log, "Softcore act as hardcore disabled") != NULL);

  /* truthiness coercion */
  rc_client_ra_set_softcore_as_hardcore(client, 7);
  CHECK("truthy 7 -> stored as 1", rc_client_ra_get_softcore_as_hardcore(client) == 1);
  rc_client_ra_set_softcore_as_hardcore(client, 0);

  /* NULL-client safety */
  rc_client_ra_set_softcore_as_hardcore(NULL, 1);
  CHECK("set on NULL client is a no-op", 1);
  CHECK("get on NULL client returns 0", rc_client_ra_get_softcore_as_hardcore(NULL) == 0);

  rc_client_destroy(client);

  printf("\n%d pass, %d fail\n", g_pass, g_fail);
  return g_fail ? 1 : 0;
}
