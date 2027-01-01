"""What Vexa answered to the order of the demo workflow, for the run's page. Fails when it didn't answer, or with an error."""
import json, sys
try:
    said = [m for m in json.load(open(sys.argv[1]))["messages"] if m.get("t")]
except (OSError, ValueError, KeyError):
    said = []
print("### Lo que pediste\n\n" + "\n".join("> " + m["t"] for m in said if m["k"] == "USER"))
last = next((m for m in reversed(said) if m["k"] in ("BUDDY", "ERROR", "USER")), None)
good = last is not None and last["k"] == "BUDDY"
if good:
    print("\n### Lo que respondió Vexa\n\n" + last["t"] + "\n\nEl vídeo está abajo, en **Artifacts** (`vexa-demo`).")
elif last and last["k"] == "ERROR":
    print("\n### No se pudo hacer\n\n" + last["t"])
    if "usage limit" in last["t"]:
        print("\nOpenCode ha llegado a su límite gratis. Lo pone OpenCode, no Vexa: prueba más tarde.")
else:
    print("\n### No se pudo hacer\n\nVexa no llegó a contestar. Mira el registro del paso del emulador.")
sys.exit(not good)
