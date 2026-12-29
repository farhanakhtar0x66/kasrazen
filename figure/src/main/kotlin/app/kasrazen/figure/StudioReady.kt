package app.kasrazen.figure

/** Exercises the 3D athlete demonstrates, in any body, without passing through itself, its clothes, the floor or the equipment. */
object StudioReady {
    operator fun contains(exerciseId: String) = exerciseId in ids

    // Written by tools/motion/ready.sh. Run it again after changing a demo, the skin or the athlete meshes.
    private val ids = """
        a_march a_skip ab_slide_out ab_slide_out_knees accel_30 accel_40 adv_tuck_back_lever adv_tuck_dragon_flag
        adv_tuck_fl_row adv_tuck_flag adv_tuck_front_lever adv_tuck_planche adv_tuck_planche_pushup adv_tuck_skin_the_cat
        aerial_cartwheel air_sit alternate_bounds angled_bridge angled_hyperextension ankle_dribbles ankle_weight_toes_to_bar
        arch_body_hold arch_hang archer_in_row archer_pullup archer_pushup archer_row archer_towel_door_row arm_circles_dry
        army_crawl around_the_world_pullup assisted_cossack_squat assisted_iron_cross assisted_pistol_squat
        assisted_sissy_squat assisted_squat aztec_pushup b_march b_skip back_leg_lift back_lever back_lever_pullout
        back_stance back_widow backstroke band_lat_pulldown banded_pallof_press beginner_shrimp_squat bench_dip
        bent_arm_pullup_to_bl bent_hip_harop_curl bent_leg_fire_hydrant bilateral_breathing bird_dog boat_pose bobbing_bubbles
        body_saw bodyline_drills box_jump boxing_bag breaststroke bridge bridge_backbend broad_jump build_up_runs
        bulgarian_dip bulgarian_split_squat bunny_hop burpee butt_kicks butterfly c2b_pullup calf_jump calf_raise carioca
        cartwheel catch_up chair_dip chair_dip_negative chair_support_hold chin_up chin_up_knee_raise clap_pullup clap_pushup
        combat_sidestroke combat_stance copenhagen_plank corkscrew cossack_squat crab_walk crane_pose cross_crunch cross_dip
        cross_stance crouch_stance crouch_start_30 crucifix_pushup crunch curtsy_lunge dead_hang decline_bridge
        decline_one_arm_pushup decline_one_leg_bridge decline_pike_pushup decline_pushup decline_sit_up deep_step_up
        deficit_split_squat depth_jump depth_pushup diamond_pushup dip dip_negative dive_start donkey_kick down_up_dog
        downward_dog_pushup dragon_flag dragon_press duck_walk easy_jog_warmup easy_kick_25 easy_swim_100 eight_angle_pose
        elbow_lever elbow_plank elevated_friction_pistol elevated_two_hand_shrimp_squat explosive_pullup explosive_pushup
        extended_pushup face_in_water falling_start_20 fast_leg fingertip_drag fingertip_hang fingertip_pushup fist_drill
        fl_to_inverted flip_turn floating floor_dip floor_shoulder_press floor_slide_pulldown flutter_kicks flying_20
        flying_30 foot_supported_l_sit forward_roll frog_stand front_crawl front_crawl_1500 front_crawl_400 front_crawl_800
        front_flip front_kick front_kick_45 front_kick_90 front_lever front_lever_negative front_lever_row front_stance
        full_planche full_squat german_hang german_hang_pullout glute_bridge good_morning grip_squeeze gym_climbing
        half_marathon half_nordic_negative handspring handstand hanging_knees_to_chest hanging_leg_raise
        hanging_oblique_knee_raise hanging_pull_fl_to_inverted hardstyle_plank harop_curl head_bridge headstand_pushup
        high_knees high_one_arm_pullup hindu_squat hip_nordic_45 hip_nordic_90 hip_openers hip_thrust hollow_hold hook_punch
        hs_lower_to_bl hspu human_flag hurdle_hops hyperextension impossible_dip incline_oa_pushup incline_pushup incline_row
        individual_medley intermediate_shrimp_squat inverted_cross inverted_hang inverted_sit_up iron_cross
        iron_cross_progression iron_cross_to_bl jab jogging jump_rope jump_step_up jumping_jacks jumping_lunge kata kick_board
        kicking_lunge kickthrough_burpee kipping_muscle_up knees_ab_wheel knuckle_archer_pushup knuckle_diamond_pushup
        knuckle_oa_pushup_negative knuckle_pp_pushup knuckle_pushup korean_dip l_hang l_sit l_sit_dip l_sit_muscle_up
        l_sit_pullup lalanne_pushup lateral_lunge learning_to_fall leg_swings light_pogos locust_pose lying_leg_raise
        lying_windshield_wiper maltese manna marathon monkey_bars mountain_climber mountain_climbing mu_negative muscle_up
        narrow_pullup natural_one_leg_press nordic_curl nordic_curl_arms_overhead nordic_curl_negative oa_bridge
        oa_dragon_flag oa_dragon_press oa_elbow_lever oa_elbow_lever_press oa_handstand_progression oa_head_bridge oa_ol_plank
        oa_plank oa_pullup_negative oa_straddle_elbow_lever oa_straight_muscle_up ol_dragon_press one_arm_ab_wheel
        one_arm_pullup one_arm_pushup one_arm_row one_arm_toes_to_bar one_leg_back_lever one_leg_bent_l_sit one_leg_bridge
        one_leg_burpee one_leg_deadlift one_leg_elbow_lever one_leg_front_lever one_leg_jump_rope one_leg_l_sit one_leg_nordic
        one_leg_planche one_leg_planche_pushup one_leg_stand open_turn open_water_10k open_water_mile parallel_squat parkour
        partial_archer_pushup partial_pike_pushup partial_pistol_squat paused_deep_squat pelican_pushup pendant_pose
        pike_pushup pike_skin_the_cat pistol_squat planche_lean planche_pushup plank plank_back_kick pogo_hops pp_pushup
        prone_kickback prone_lat_pulldown pull_360 pullover pullup pullup_negative push_glide push_glide_drill pushup
        race_model_100 race_pace_50 resisted_sprint reverse_corkscrew reverse_crunch reverse_elbow_plank
        reverse_hyperextension reverse_plank reverse_snow_angels rider_stance ring_ab_rollout ring_adv_tuck_planche
        ring_adv_tuck_planche_pushup ring_archer_pushup ring_curl ring_dip ring_dip_negative ring_elbow_lever ring_flye
        ring_frog_stand ring_handstand ring_hspu ring_l_sit_dip ring_l_sit_pullup ring_leg_curl ring_oa_pushup
        ring_one_leg_planche ring_one_leg_planche_pushup ring_pallof_press ring_planche ring_planche_pushup ring_pushup
        ring_sa_frog_stand ring_shoulder_stand ring_straddle_oa_pushup ring_straddle_planche ring_straddle_planche_pushup
        ring_strap_hspu ring_support_hold ring_tuck_planche ring_tuck_planche_pushup ring_wall_maltese_pushup
        ring_wall_pp_pushup ring_wide_dip ring_wide_hspu ring_wide_l_pullup ring_wide_pullup ring_wide_pushup roll_burpee
        rope_climbing rope_pullup roundhouse_kick row rto_45_dip rto_75_dip rto_90_dip rto_archer_pushup rto_dip rto_l_sit
        rto_maltese_pushup rto_pp_pushup rto_pushup rto_support_hold run_10k run_3k run_5k russian_dip sa_planche_to_hs
        scapular_pull scissor_kicks sculling seated_pike_leg_lift shadow_boxing short_nordic_negative shoulder_band_work
        shoulder_bridge shrimp_squat side_hyperextension side_kick side_kick_45 side_kick_90 side_plank side_plank_leg_raise
        side_plank_star side_to_side_pushup sidestroke single_arm_free single_leg_bounds single_leg_calf_raise
        single_leg_floor_dip single_leg_glute_bridge single_leg_hops single_leg_sliding_curl single_leg_wall_sit sissy_squat
        sit_up skater_hops skips_for_height slackline sliding_flye sliding_leg_curl sliding_pushup sparring
        special_endurance_150 special_endurance_250 speed_bounds speed_endurance_100 speed_endurance_60 sphinx_pushup
        split_runs split_squat sprint squat_jump squat_sky_reach stair_sprint standing_leg_curl step_down step_up
        straddle_back_lever straddle_dragon_flag straddle_elbow_lever straddle_fl_row straddle_flag straddle_front_lever
        straddle_l_sit straddle_oa_handstand straddle_oa_plank straddle_oa_pushup straddle_oa_row straddle_planche
        straddle_planche_pushup straight_leg_ab_wheel straight_leg_ab_wheel_negative straight_leg_ab_wheel_ramp
        straight_leg_bound straight_leg_fire_hydrant straight_oa_handstand straight_punch streamline_kick streamline_stretch
        strict_bar_muscle_up strides superman superman_plank support_hold support_press swallow_pose swim_100_repeats
        swim_25_sprints swim_3k swim_5k swim_basics switchgrip_pullup table_bridge table_curl table_pose teardrop_bow_pose
        tempo_squat threshold_set tiger_bend_pushup toes_to_bar tornado_kick tournament towel_curl towel_door_row
        towel_door_row_one_arm towel_door_row_pause towel_door_row_steep towel_pullup treading_water tuck_back_lever
        tuck_dragon_flag_negative tuck_fl_row tuck_flag tuck_front_lever tuck_handstand tuck_ice_cream_maker tuck_jump
        tuck_jump_burpee tuck_l_sit tuck_l_sit_dip tuck_one_leg_nordic tuck_planche tuck_planche_pushup tuck_skin_the_cat
        tuck_up_crunch tuck_v_up two_finger_pushup two_hand_shrimp_squat typewriter_pullup underwater_dolphin uneven_pullup
        uneven_pushup uphill_sprint v_cartwheel v_sit_120 v_sit_135 v_sit_140 v_sit_155 v_sit_170 v_sit_45 v_sit_75 v_sit_90
        v_up vertical_flag vertical_row victorian_cross walking_lunge_reach wall_handstand wall_headstand
        wall_headstand_pushup wall_headstand_pushup_negative wall_hspu wall_maltese_pushup wall_plank wall_pp_pushup
        wall_pushup wall_sit wall_switch weighted_ab_wheel weighted_dragon_flag weighted_pistol_squat wheel_kick wicket_runs
        wide_grip_l_sit wide_muscle_up wide_pullup wide_pushup wide_row windshield_wiper wrist_prep
    """.split(Regex("\\s+")).filterTo(HashSet()) { it.isNotEmpty() }
}
