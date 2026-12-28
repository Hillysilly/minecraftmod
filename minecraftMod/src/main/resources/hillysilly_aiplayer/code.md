Code is a script with while, if and else, played by the body many times a second. Save it with save_script (code), run it with run_script.

It goes from top to bottom. An action takes as long as it takes, and the next line waits for it:

    whenever (in_cloud()) leave_cloud();
    whenever (health() < 8) { keep_away("blaze", 16); eat(); }

    let kills = 0;
    while (kills < 5 && has("arrow")) {
      let blaze = nearest("blaze", 40);
      if (!blaze) {
        wait(1);
      } else if (incoming()) {
        block(blaze);
      } else if (distance(blaze) < 5) {
        hit(blaze);
      } else {
        shoot(blaze);
      }
      if (blaze && !exists(blaze)) kills += 1;
    }
    collect_items(16);
    done("5 blazes dead");

What there is:
- while (...) {...}, repeat (n) {...}, if (...) {...} else if (...) {...} else {...}, break, continue, return.
- let name = value; name = value; += and -=. Variables are the same everywhere in the code. A name that is never set has to come with run_script, in args.
- + - * / %, == != < > <= >=, && || !, "text", 12.5, true, false, null, ["a", "b"]. Comments with //.
- done("why") ends it well, fail("why") ends it badly, and the operator asks you what now.
- whenever (...) {...} stands at the top, outside everything else. Its condition is looked at all the time, whatever is being done; when it holds, its block breaks in, and then the rest goes on where it was. The first one written goes first. Use it for what can't wait, and make sure its block changes what set it off.
- An action that fails ends nothing. let ok = shoot("ghast"); if (!ok) ... tells, and so do worked() and why() afterwards. If nothing works for 30 seconds the code fails by itself.
- While your code is fighting, the body leaves it to you: it does not hit back by itself, unless something attacks that your code has not asked about. whenever (threat()) fight(threat()); looks after everything else that comes. Lava, fire and drowning it always looks after itself.

A target is a kind like "zombie", "hostile" for any monster, "end_crystal", "#123", a player's name, a list of those in order of importance, or what nearest() or threat() gave. Always the nearest one.

Checks, for conditions. They answer at once. About something that isn't there they answer null, and comparing that is false:
- exists(target, radius), count(target, radius), nearest(target, radius): radius is 64 unless you say
- distance(target), distance(x, y, z), can_see(target), x(target), y(target), z(target), name(target)
- health(target), max_health(target); without a target, your own. Also food() (0 to 20), armor(), has("arrow") (how many), on_fire(), in_water(), in_cloud() (dragon's breath, poison)
- flying(target), landed(target): in the air or not; for the dragon, landed is when it sits on its perch
- aiming(target): drawing a bow or about to spit; about_to_blow(target): a creeper; incoming(): something is flying at you
- threat(): the monster that most needs dealing with, or null; attacker(): who hit you in the last 5 seconds
- block_at(x, y, z), time_of_day() (0 to 24000), dimension(), elapsed() (seconds since it began), random(), min, max, abs, round

Moves, for fights. Each is short, so go round in a loop:
- shoot(target): one arrow, drawn all the way, about a second, at the nearest one it can see. If it can see none, and it is something that stays put, it finds or builds a place to shoot from, often high up, so come down again afterwards; shoot(target, climb: false) fails instead. It keeps out of the blast of a crystal
- hit(target): goes up to it and strikes once with the best weapon, fully charged; the head, for the dragon. Gives up after 4 seconds
- fight(target): the body's own way of fighting it, until it is dead: sword, bow, shield, footwork. Good against anything ordinary
- block(target, seconds): shield up, facing it or what is flying at you; 1 second unless you say
- keep_away(target, distance): until all of them are that far off; 12 unless you say
- go_near(target, distance), circle(target, distance): two seconds of running round it
- take_cover(target): to where it can't see you
- leave_cloud(), eat() until full, eat("golden_apple") when hurt, wait(seconds)

Every order works too, and takes as long as it always does, with names for the arguments: goto(x: 10, y: 64, z: -3, range: 2) (without y any height will do, the top of a pillar too); attack(targets: ["zombie"], count: 3); mine_blocks("iron_ore", 5); use_item(item: "bed", x: "^1", y: "^0", z: "^0"); run_script("other"). "^1" counts from where the code began, "~1" from where you stand.
